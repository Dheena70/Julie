package chatbot.system;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Maintains per-session browser navigation state (active Chrome profile, active URL,
 * numbered links from searches or inspected pages) and provides live scrolling, page
 * form/link inspection, and Windows UI-Automation form filling for slow multi-step workflows.
 */
public final class BrowserSessionHelper {

    public record LinkItem(int index, String title, String url) {}
    public record FormField(int index, String tag, String type, String name, String id, String placeholder, String label) {}

    public static final class SessionState {
        public volatile String activeProfile = "Alone";
        public volatile String activeUrl = "";
        public final List<LinkItem> links = new ArrayList<>();
        public final List<FormField> formFields = new ArrayList<>();
    }

    private static final ConcurrentHashMap<String, SessionState> SESSIONS = new ConcurrentHashMap<>();
    private static volatile boolean testMode = Boolean.getBoolean("jarvis.test");

    public static void setTestMode(boolean enabled) {
        testMode = enabled;
    }

    private static boolean isTestMode() {
        return testMode || Boolean.getBoolean("jarvis.test");
    }
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private static final Pattern TITLE_RE = Pattern.compile("(?is)<title[^>]*>(.*?)</title>");
    private static final Pattern LINK_RE = Pattern.compile("(?is)<a\\b[^>]*href\\s*=\\s*[\"']([^\"'#][^\"']*)[\"'][^>]*>(.*?)</a>");
    private static final Pattern INPUT_RE = Pattern.compile("(?is)<(input|textarea|select|button)\\b([^>]*)>");
    private static final Pattern TAG_STRIP = Pattern.compile("<[^>]+>");

    private BrowserSessionHelper() {}

    public static SessionState getSession(String sessionId) {
        String key = (sessionId == null || sessionId.isBlank()) ? "default" : sessionId;
        return SESSIONS.computeIfAbsent(key, k -> new SessionState());
    }

    public static void clearSessionForTest(String sessionId) {
        if (sessionId == null) SESSIONS.clear();
        else SESSIONS.remove(sessionId);
    }

    public static void recordProfileAndLinks(String sessionId, String profileName, String url, List<LinkItem> newLinks) {
        SessionState state = getSession(sessionId);
        if (profileName != null && !profileName.isBlank()) {
            state.activeProfile = profileName;
        }
        if (url != null && !url.isBlank()) {
            state.activeUrl = url;
        }
        if (newLinks != null && !newLinks.isEmpty()) {
            synchronized (state.links) {
                state.links.clear();
                state.links.addAll(newLinks);
            }
        }
    }

    public static String openLink(String sessionId, int oneBasedIndex, String matchQuery) {
        SessionState state = getSession(sessionId);
        LinkItem chosen = null;

        synchronized (state.links) {
            if (state.links.isEmpty()) {
                return "No saved search or page links in this session yet, Boss. Run a search first (e.g. search_google or inspect_browser_page).";
            }
            if (oneBasedIndex >= 1 && oneBasedIndex <= state.links.size()) {
                chosen = state.links.get(oneBasedIndex - 1);
            } else if (matchQuery != null && !matchQuery.isBlank()) {
                String q = matchQuery.trim().toLowerCase(Locale.ROOT);
                for (LinkItem item : state.links) {
                    if (item.title().toLowerCase(Locale.ROOT).contains(q)
                            || item.url().toLowerCase(Locale.ROOT).contains(q)) {
                        chosen = item;
                        break;
                    }
                }
            }
            if (chosen == null) {
                return "Link #" + oneBasedIndex + " not found. Currently available links: " + state.links.size();
            }
        }

        if (!UriGuard.isAllowed(chosen.url())) {
            return "Blocked unsafe URL for link #" + chosen.index() + ": " + chosen.url();
        }

        String profile = state.activeProfile != null && !state.activeProfile.isBlank() ? state.activeProfile : "Alone";
        String launchResult = isTestMode()
                ? "Simulated open in test mode: " + chosen.url()
                : ChromeProfileHelper.launchChrome(profile, chosen.url());
        state.activeUrl = chosen.url();

        String inspection = inspectPage(sessionId, chosen.url());
        return launchResult + "\nOpened Link #" + chosen.index() + ": " + chosen.title() + " (" + chosen.url() + ")\n\n" + inspection;
    }

    public static String inspectPage(String sessionId, String urlOverride) {
        SessionState state = getSession(sessionId);
        String targetUrl = (urlOverride != null && !urlOverride.isBlank()) ? urlOverride.trim() : state.activeUrl;
        if (targetUrl == null || targetUrl.isBlank()) {
            return "No active webpage URL in this browser session yet, Boss.";
        }
        if (isTestMode()) {
            return "Page inspection skipped in test mode for " + targetUrl;
        }
        if (!UriGuard.isAllowed(targetUrl)) {
            return "Blocked invalid URL: " + targetUrl;
        }

        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(targetUrl))
                    .timeout(Duration.ofSeconds(10))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/120.0")
                    .GET()
                    .build();
            HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() >= 400) {
                return "Opened " + targetUrl + " (HTTP " + resp.statusCode() + "; page HTML could not be scraped).";
            }
            String html = resp.body();
            return parseAndStoreHtmlSnapshot(sessionId, targetUrl, html);
        } catch (Exception e) {
            return "Opened " + targetUrl + " (live HTML preview unavailable: " + e.getMessage() + ").";
        }
    }

    /** Parses HTML links and form fields cleanly (exposed package-public for unit tests too). */
    public static String parseAndStoreHtmlSnapshot(String sessionId, String baseUrl, String html) {
        if (html == null) html = "";
        SessionState state = getSession(sessionId);
        state.activeUrl = baseUrl;

        String title = "";
        Matcher tm = TITLE_RE.matcher(html);
        if (tm.find()) {
            title = LiveSearchHelper.sanitizeUntrusted(TAG_STRIP.matcher(tm.group(1)).replaceAll("").trim());
        }

        List<LinkItem> extractedLinks = new ArrayList<>();
        Matcher lm = LINK_RE.matcher(html);
        URI baseUri = null;
        try { baseUri = URI.create(baseUrl); } catch (Exception ignored) {}

        while (lm.find() && extractedLinks.size() < 15) {
            String rawHref = lm.group(1).trim();
            if (rawHref.startsWith("javascript:") || rawHref.startsWith("mailto:") || rawHref.startsWith("tel:")) continue;
            String linkText = LiveSearchHelper.sanitizeUntrusted(
                    TAG_STRIP.matcher(lm.group(2)).replaceAll("").replaceAll("\\s+", " ").trim());
            if (linkText.isEmpty() || linkText.length() > 100) continue;
            String absUrl = rawHref;
            try {
                if (baseUri != null) absUrl = baseUri.resolve(rawHref).toString();
            } catch (Exception ignored) {}
            if (!UriGuard.isAllowed(absUrl)) continue;
            extractedLinks.add(new LinkItem(extractedLinks.size() + 1, linkText, absUrl));
        }
        if (!extractedLinks.isEmpty()) {
            synchronized (state.links) {
                state.links.clear();
                state.links.addAll(extractedLinks);
            }
        }

        List<FormField> fields = new ArrayList<>();
        Matcher fm = INPUT_RE.matcher(html);
        while (fm.find() && fields.size() < 20) {
            String tag = fm.group(1).toLowerCase(Locale.ROOT);
            String attrs = fm.group(2);
            String type = extractAttr(attrs, "type");
            if ("hidden".equalsIgnoreCase(type)) continue;
            String name = extractAttr(attrs, "name");
            String id = extractAttr(attrs, "id");
            String placeholder = extractAttr(attrs, "placeholder");
            String aria = extractAttr(attrs, "aria-label");
            String valueAttr = extractAttr(attrs, "value");
            String label = !aria.isEmpty() ? aria : (!placeholder.isEmpty() ? placeholder : (!name.isEmpty() ? name : (!id.isEmpty() ? id : valueAttr)));
            fields.add(new FormField(fields.size() + 1, tag, type, name, id, placeholder, LiveSearchHelper.sanitizeUntrusted(label)));
        }
        synchronized (state.formFields) {
            state.formFields.clear();
            state.formFields.addAll(fields);
        }

        StringBuilder sb = new StringBuilder();
        sb.append("Active Page: ").append(title.isEmpty() ? baseUrl : title).append(" (").append(baseUrl).append(")\n");
        sb.append("<untrusted_page_data>\n");
        if (!extractedLinks.isEmpty()) {
            sb.append("Top Links on Page:\n");
            for (LinkItem l : extractedLinks) {
                sb.append("  ").append(l.index()).append(". ").append(l.title()).append(" -> ").append(l.url()).append("\n");
            }
        }
        if (!fields.isEmpty()) {
            sb.append("Detected Form Controls:\n");
            for (FormField f : fields) {
                sb.append("  #").append(f.index()).append(" <").append(f.tag()).append(">")
                        .append(f.type().isEmpty() ? "" : " type=" + f.type())
                        .append(f.name().isEmpty() ? "" : " name=" + f.name())
                        .append(f.label().isEmpty() ? "" : " label=" + f.label())
                        .append("\n");
            }
        } else {
            sb.append("Detected Form Controls: None\n");
        }
        sb.append("</untrusted_page_data>");
        return sb.toString();
    }

    private static String extractAttr(String attrs, String attrName) {
        Pattern p = Pattern.compile("(?i)\\b" + attrName + "\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))");
        Matcher m = p.matcher(attrs);
        if (!m.find()) return "";
        for (int g = 1; g <= 3; g++) {
            if (m.group(g) != null) return m.group(g).trim();
        }
        return "";
    }

    /** Scrolls the active Chrome browser window cleanly via Win32 focus + SendKeys/Page keys. */
    public static String scrollBrowser(String direction, int steps) {
        if (isTestMode()) {
            return "Scrolled " + direction + " by " + steps + " step(s) (test mode).";
        }
        String dir = direction == null ? "down" : direction.trim().toLowerCase(Locale.ROOT);
        int repeat = Math.max(1, Math.min(10, steps));

        String keyCode;
        if (dir.contains("top") || dir.contains("start")) {
            keyCode = "^{HOME}";
            repeat = 1;
        } else if (dir.contains("bottom") || dir.contains("end")) {
            keyCode = "^{END}";
            repeat = 1;
        } else if (dir.contains("up")) {
            keyCode = "{PGUP}";
        } else {
            keyCode = "{PGDN}";
        }

        String ps = "$ws = New-Object -ComObject WScript.Shell; "
                + "$procs = Get-Process -Name chrome -ErrorAction SilentlyContinue | Where-Object { $_.MainWindowHandle -ne 0 }; "
                + "if (-not $procs) { Write-Output 'NO_CHROME_WINDOW'; exit 0 }; "
                + "$ok = $ws.AppActivate(($procs | Select-Object -First 1).Id); "
                + "if (-not $ok) { $ws.AppActivate('Chrome') | Out-Null }; "
                + "Start-Sleep -Milliseconds 180; "
                + "Add-Type -AssemblyName System.Windows.Forms; "
                + "for ($i=0; $i -lt " + repeat + "; $i++) { "
                + "  [System.Windows.Forms.SendKeys]::SendWait(" + ShellRunner.psQuote(keyCode) + "); "
                + "  Start-Sleep -Milliseconds 120 "
                + "}; "
                + "Write-Output 'SCROLLED_OK'";

        ShellRunner.Result res = ShellRunner.powershell(ps, Duration.ofSeconds(6));
        if (res.output() != null && res.output().contains("NO_CHROME_WINDOW")) {
            return "No active Google Chrome window is currently open to scroll, Boss.";
        }
        if (res.exitCode() == 0 && res.output() != null && res.output().contains("SCROLLED_OK")) {
            return "Scrolled Chrome " + dir + " (" + repeat + " step(s)), Boss.";
        }
        return "Attempted to scroll Chrome " + dir + ": " + res.output();
    }

    /**
     * Fills form fields in the active Chrome window using Windows UI Automation (when available)
     * or safe Tab + clipboard typing fallback. Submit is optional and caller-gated.
     */
    public static String fillActiveForm(String fieldsJson, boolean submit) {
        if (fieldsJson == null || fieldsJson.isBlank()) {
            return "No field values provided to fill.";
        }
        Map<String, String> fieldMap = new LinkedHashMap<>();
        try {
            JsonElement el = JsonParser.parseString(fieldsJson);
            if (!el.isJsonObject()) return "fields_json must be a JSON object of fieldName: value.";
            for (Map.Entry<String, JsonElement> e : el.getAsJsonObject().entrySet()) {
                String k = e.getKey().trim();
                String v = e.getValue().isJsonNull() ? "" : e.getValue().getAsString();
                if (!k.isEmpty()) fieldMap.put(k, v);
            }
        } catch (Exception e) {
            return "Invalid fields_json: " + e.getMessage();
        }
        if (fieldMap.isEmpty()) return "No fields specified in fields_json.";

        if (isTestMode()) {
            return "Simulated filling " + fieldMap.size() + " field(s), submit=" + submit;
        }

        // Build PowerShell UIAutomation script writing each key/value via safe psQuote literals
        StringBuilder ps = new StringBuilder();
        ps.append("Add-Type -AssemblyName UIAutomationClient; ");
        ps.append("Add-Type -AssemblyName UIAutomationTypes; ");
        ps.append("Add-Type -AssemblyName System.Windows.Forms; ");
        ps.append("$ws = New-Object -ComObject WScript.Shell; ");
        ps.append("$procs = Get-Process -Name chrome -ErrorAction SilentlyContinue | Where-Object { $_.MainWindowHandle -ne 0 }; ");
        ps.append("if (-not $procs) { Write-Output 'NO_CHROME_WINDOW'; exit 0 }; ");
        ps.append("$hwnd = ($procs | Select-Object -First 1).MainWindowHandle; ");
        ps.append("$ws.AppActivate(($procs | Select-Object -First 1).Id) | Out-Null; ");
        ps.append("Start-Sleep -Milliseconds 250; ");
        ps.append("$root = [System.Windows.Automation.AutomationElement]::FromHandle($hwnd); ");
        ps.append("$condEdit = New-Object System.Windows.Automation.PropertyCondition([System.Windows.Automation.AutomationElement]::ControlTypeProperty, [System.Windows.Automation.ControlType]::Edit); ");
        ps.append("$edits = $root.FindAll([System.Windows.Automation.TreeScope]::Descendants, $condEdit); ");
        ps.append("$filled = @(); $missed = @(); ");

        int seqIdx = 0;
        for (Map.Entry<String, String> entry : fieldMap.entrySet()) {
            String needle = entry.getKey();
            String val = entry.getValue();
            ps.append("$target = $null; ");
            ps.append("$needle = ").append(ShellRunner.psQuote(needle.toLowerCase(Locale.ROOT))).append("; ");
            ps.append("foreach ($ed in $edits) { "
                    + "$nm = ($ed.Current.Name + ' ' + $ed.Current.AutomationId).ToLower(); "
                    + "if ($nm.Contains($needle)) { $target = $ed; break } "
                    + "}; ");
            ps.append("if (-not $target -and $edits.Count -gt ").append(seqIdx).append(") { "
                    + "$target = $edits[").append(seqIdx).append("] }; ");
            ps.append("if ($target) { "
                    + "try { "
                    + "$target.SetFocus(); Start-Sleep -Milliseconds 80; "
                    + "$vp = $null; "
                    + "if ($target.TryGetCurrentPattern([System.Windows.Automation.ValuePattern]::Pattern, [ref]$vp)) { "
                    + "$vp.SetValue(").append(ShellRunner.psQuote(val)).append(") "
                    + "} else { "
                    + "[System.Windows.Forms.Clipboard]::SetText(").append(ShellRunner.psQuote(val)).append("); "
                    + "[System.Windows.Forms.SendKeys]::SendWait('^a^v'); "
                    + "}; "
                    + "$filled += ").append(ShellRunner.psQuote(needle)).append("; "
                    + "} catch { $missed += ").append(ShellRunner.psQuote(needle)).append(" } "
                    + "} else { $missed += ").append(ShellRunner.psQuote(needle)).append(" }; ");
            seqIdx++;
        }

        if (submit) {
            ps.append("Start-Sleep -Milliseconds 150; [System.Windows.Forms.SendKeys]::SendWait('{ENTER}'); ");
        }
        ps.append("Write-Output ('FILLED=' + ($filled -join ',') + '|MISSED=' + ($missed -join ',') + '|EDITS=' + $edits.Count)");

        ShellRunner.Result res = ShellRunner.powershell(ps.toString(), Duration.ofSeconds(12));
        String out = res.output() != null ? res.output() : "";
        if (out.contains("NO_CHROME_WINDOW")) {
            return "No active Google Chrome window is open to fill the form, Boss.";
        }
        return "Form fill result: " + out + (submit ? " (Enter submitted)" : " (filled without submitting; say submit if ready)");
    }

    public static boolean isFinalSubmitLabel(String label) {
        if (label == null) return false;
        String s = label.trim().toLowerCase(Locale.ROOT);
        return s.contains("submit application")
                || s.contains("submit form")
                || s.contains("confirm & submit")
                || s.contains("confirm and submit")
                || s.contains("send application")
                || s.contains("complete application")
                || s.contains("place order")
                || s.contains("pay now")
                || s.equals("submit");
    }

    /**
     * Lists interactive buttons, links, tabs, checkboxes, and inputs in the foreground Chrome window
     * via Windows UI Automation (no blind coordinates needed).
     */
    public static String listUiControls(String filter) {
        String needle = filter == null ? "" : filter.trim().toLowerCase(Locale.ROOT);
        if (isTestMode()) {
            return "Simulated Chrome UI controls"
                    + (needle.isEmpty() ? "" : " matching '" + needle + "'")
                    + ":\n[1] Button | Easy Apply\n[2] Button | Upload resume\n[3] Button | Submit application";
        }

        StringBuilder ps = new StringBuilder();
        ps.append("Add-Type -AssemblyName UIAutomationClient; ");
        ps.append("Add-Type -AssemblyName UIAutomationTypes; ");
        ps.append("$procs = Get-Process -Name chrome -ErrorAction SilentlyContinue | Where-Object { $_.MainWindowHandle -ne 0 }; ");
        ps.append("if (-not $procs) { Write-Output 'NO_CHROME_WINDOW'; exit 0 }; ");
        ps.append("$hwnd = ($procs | Select-Object -First 1).MainWindowHandle; ");
        ps.append("$root = [System.Windows.Automation.AutomationElement]::FromHandle($hwnd); ");
        ps.append("$cond = New-Object System.Windows.Automation.OrCondition(");
        ps.append("New-Object System.Windows.Automation.PropertyCondition([System.Windows.Automation.AutomationElement]::ControlTypeProperty,[System.Windows.Automation.ControlType]::Button),");
        ps.append("New-Object System.Windows.Automation.PropertyCondition([System.Windows.Automation.AutomationElement]::ControlTypeProperty,[System.Windows.Automation.ControlType]::Hyperlink),");
        ps.append("New-Object System.Windows.Automation.PropertyCondition([System.Windows.Automation.AutomationElement]::ControlTypeProperty,[System.Windows.Automation.ControlType]::MenuItem),");
        ps.append("New-Object System.Windows.Automation.PropertyCondition([System.Windows.Automation.AutomationElement]::ControlTypeProperty,[System.Windows.Automation.ControlType]::CheckBox),");
        ps.append("New-Object System.Windows.Automation.PropertyCondition([System.Windows.Automation.AutomationElement]::ControlTypeProperty,[System.Windows.Automation.ControlType]::RadioButton),");
        ps.append("New-Object System.Windows.Automation.PropertyCondition([System.Windows.Automation.AutomationElement]::ControlTypeProperty,[System.Windows.Automation.ControlType]::TabItem)); ");
        ps.append("$all = $root.FindAll([System.Windows.Automation.TreeScope]::Descendants, $cond); ");
        ps.append("$needle = ").append(ShellRunner.psQuote(needle)).append("; ");
        ps.append("$out = @(); $idx = 0; ");
        ps.append("foreach ($el in $all) { ");
        ps.append("  $nm = ''; try { $nm = $el.Current.Name } catch {}; ");
        ps.append("  if ([string]::IsNullOrWhiteSpace($nm)) { continue }; ");
        ps.append("  if (-not $el.Current.IsEnabled) { continue }; ");
        ps.append("  $idx++; ");
        ps.append("  if ($needle -and -not $nm.ToLower().Contains($needle)) { continue }; ");
        ps.append("  $role = $el.Current.ControlType.ProgrammaticName.Replace('ControlType.',''); ");
        ps.append("  $out += ('[' + $idx + '] ' + $role + ' | ' + $nm.Replace(\"`n\",' ').Replace(\"`r\",' ')); ");
        ps.append("  if ($out.Count -ge 40) { break } ");
        ps.append("}; ");
        ps.append("if ($out.Count -eq 0) { Write-Output 'NO_CONTROLS_MATCHED' } else { Write-Output ($out -join \"`n\") }");

        ShellRunner.Result res = ShellRunner.powershell(ps.toString(), Duration.ofSeconds(12));
        String out = res.output() != null ? res.output().trim() : "";
        if (out.contains("NO_CHROME_WINDOW")) {
            return "No active Google Chrome window is open to inspect, Boss.";
        }
        if (out.isEmpty() || out.contains("NO_CONTROLS_MATCHED")) {
            return "No matching interactive controls found in Chrome"
                    + (needle.isEmpty() ? "." : " for '" + needle + "'.");
        }
        return "Interactive Chrome controls:\n" + out;
    }

    /**
     * Clicks a button, link, tab, checkbox, or list item inside the active Chrome window by
     * visible label substring or 1-based index using UI Automation Invoke/Select/bounding-rect click.
     */
    public static String clickUiElement(String label, int oneBasedIndex) {
        String needle = label == null ? "" : label.trim();
        if (needle.isEmpty() && oneBasedIndex < 1) {
            return "Please provide a button/link label or 1-based control index to click.";
        }
        if (isTestMode()) {
            return "Simulated clicking Chrome UI control"
                    + (!needle.isEmpty() ? " '" + needle + "'" : " #" + oneBasedIndex);
        }

        StringBuilder ps = new StringBuilder();
        ps.append("Add-Type -AssemblyName UIAutomationClient; ");
        ps.append("Add-Type -AssemblyName UIAutomationTypes; ");
        ps.append("Add-Type -TypeDefinition 'using System; using System.Runtime.InteropServices; public class JClick { [DllImport(\"user32.dll\")] public static extern bool SetCursorPos(int X, int Y); [DllImport(\"user32.dll\")] public static extern void mouse_event(uint dwFlags, int dx, int dy, uint dwData, int dwExtraInfo); }'; ");
        ps.append("$ws = New-Object -ComObject WScript.Shell; ");
        ps.append("$procs = Get-Process -Name chrome -ErrorAction SilentlyContinue | Where-Object { $_.MainWindowHandle -ne 0 }; ");
        ps.append("if (-not $procs) { Write-Output 'NO_CHROME_WINDOW'; exit 0 }; ");
        ps.append("$p = $procs | Select-Object -First 1; ");
        ps.append("$ws.AppActivate($p.Id) | Out-Null; Start-Sleep -Milliseconds 200; ");
        ps.append("$root = [System.Windows.Automation.AutomationElement]::FromHandle($p.MainWindowHandle); ");
        ps.append("$cond = New-Object System.Windows.Automation.OrCondition(");
        ps.append("New-Object System.Windows.Automation.PropertyCondition([System.Windows.Automation.AutomationElement]::ControlTypeProperty,[System.Windows.Automation.ControlType]::Button),");
        ps.append("New-Object System.Windows.Automation.PropertyCondition([System.Windows.Automation.AutomationElement]::ControlTypeProperty,[System.Windows.Automation.ControlType]::Hyperlink),");
        ps.append("New-Object System.Windows.Automation.PropertyCondition([System.Windows.Automation.AutomationElement]::ControlTypeProperty,[System.Windows.Automation.ControlType]::MenuItem),");
        ps.append("New-Object System.Windows.Automation.PropertyCondition([System.Windows.Automation.AutomationElement]::ControlTypeProperty,[System.Windows.Automation.ControlType]::CheckBox),");
        ps.append("New-Object System.Windows.Automation.PropertyCondition([System.Windows.Automation.AutomationElement]::ControlTypeProperty,[System.Windows.Automation.ControlType]::RadioButton),");
        ps.append("New-Object System.Windows.Automation.PropertyCondition([System.Windows.Automation.AutomationElement]::ControlTypeProperty,[System.Windows.Automation.ControlType]::TabItem)); ");
        ps.append("$all = $root.FindAll([System.Windows.Automation.TreeScope]::Descendants, $cond); ");
        ps.append("$needle = ").append(ShellRunner.psQuote(needle.toLowerCase(Locale.ROOT))).append("; ");
        ps.append("$wantIdx = ").append(oneBasedIndex).append("; ");
        ps.append("$target = $null; $idx = 0; ");
        ps.append("foreach ($el in $all) { ");
        ps.append("  $nm = ''; try { $nm = $el.Current.Name } catch {}; ");
        ps.append("  if ([string]::IsNullOrWhiteSpace($nm) -or -not $el.Current.IsEnabled) { continue }; ");
        ps.append("  $idx++; ");
        ps.append("  if ($wantIdx -gt 0 -and $idx -eq $wantIdx) { $target = $el; break }; ");
        ps.append("  if ($needle -and $nm.ToLower().Contains($needle)) { $target = $el; break } ");
        ps.append("}; ");
        ps.append("if (-not $target) { Write-Output 'CONTROL_NOT_FOUND'; exit 0 }; ");
        ps.append("$tName = $target.Current.Name; ");
        ps.append("$ip = $null; $sp = $null; $tp = $null; ");
        ps.append("if ($target.TryGetCurrentPattern([System.Windows.Automation.InvokePattern]::Pattern, [ref]$ip)) { $ip.Invoke(); Write-Output ('CLICKED_INVOKE:' + $tName); exit 0 }; ");
        ps.append("if ($target.TryGetCurrentPattern([System.Windows.Automation.TogglePattern]::Pattern, [ref]$tp)) { $tp.Toggle(); Write-Output ('CLICKED_TOGGLE:' + $tName); exit 0 }; ");
        ps.append("if ($target.TryGetCurrentPattern([System.Windows.Automation.SelectionItemPattern]::Pattern, [ref]$sp)) { $sp.Select(); Write-Output ('CLICKED_SELECT:' + $tName); exit 0 }; ");
        ps.append("$rect = $target.Current.BoundingRectangle; ");
        ps.append("if ($rect.IsEmpty -or $rect.Width -le 0) { Write-Output ('NO_BOUNDS:' + $tName); exit 0 }; ");
        ps.append("$cx = [int]($rect.Left + ($rect.Width / 2)); $cy = [int]($rect.Top + ($rect.Height / 2)); ");
        ps.append("[JClick]::SetCursorPos($cx, $cy) | Out-Null; Start-Sleep -Milliseconds 60; ");
        ps.append("[JClick]::mouse_event(2, 0, 0, 0, 0); [JClick]::mouse_event(4, 0, 0, 0, 0); ");
        ps.append("Write-Output ('CLICKED_MOUSE:' + $tName + ' @ ' + $cx + ',' + $cy)");

        ShellRunner.Result res = ShellRunner.powershell(ps.toString(), Duration.ofSeconds(12));
        String out = res.output() != null ? res.output().trim() : "";
        if (out.contains("NO_CHROME_WINDOW")) {
            return "No active Google Chrome window is open to click controls, Boss.";
        }
        if (out.contains("CONTROL_NOT_FOUND")) {
            return "Could not find an enabled Chrome button/link matching '"
                    + (!needle.isEmpty() ? needle : "#" + oneBasedIndex)
                    + "'. Try inspect_ui_controls first to see exact control names.";
        }
        return "Chrome UI click result: " + out;
    }

    /**
     * Completes an active Windows File Explorer "Open" / file-upload dialog by typing a validated
     * local document path (e.g., Deena R - Resume.pdf) and confirming Open.
     */
    public static String uploadResumeInFileDialog(String validatedAbsolutePath) {
        if (validatedAbsolutePath == null || validatedAbsolutePath.isBlank()) {
            return "No validated document path provided for upload dialog.";
        }
        if (isTestMode()) {
            return "Simulated uploading file in Windows File Picker dialog: " + validatedAbsolutePath;
        }

        StringBuilder ps = new StringBuilder();
        ps.append("Add-Type -AssemblyName UIAutomationClient; ");
        ps.append("Add-Type -AssemblyName UIAutomationTypes; ");
        ps.append("Add-Type -AssemblyName System.Windows.Forms; ");
        ps.append("$root = [System.Windows.Automation.AutomationElement]::RootElement; ");
        ps.append("$dlg = $null; ");
        ps.append("for ($try = 0; $try -lt 6 -and -not $dlg; $try++) { ");
        ps.append("  $wins = $root.FindAll([System.Windows.Automation.TreeScope]::Children, (New-Object System.Windows.Automation.PropertyCondition([System.Windows.Automation.AutomationElement]::ControlTypeProperty,[System.Windows.Automation.ControlType]::Window))); ");
        ps.append("  foreach ($w in $wins) { ");
        ps.append("    $cls = ''; $ttl = ''; try { $cls = $w.Current.ClassName; $ttl = $w.Current.Name } catch {}; ");
        ps.append("    if ($cls -eq '#32770' -and ($ttl -match '(?i)open|choose|upload|select file')) { $dlg = $w; break }; ");
        ps.append("    if ($ttl -match '(?i)^open$|^file upload$|^choose file to upload$') { $dlg = $w; break } ");
        ps.append("  }; ");
        ps.append("  if (-not $dlg) { Start-Sleep -Milliseconds 400 } ");
        ps.append("}; ");
        ps.append("if (-not $dlg) { Write-Output 'NO_FILE_DIALOG'; exit 0 }; ");
        ps.append("$edit = $dlg.FindFirst([System.Windows.Automation.TreeScope]::Descendants, (New-Object System.Windows.Automation.PropertyCondition([System.Windows.Automation.AutomationElement]::AutomationIdProperty,'1148'))); ");
        ps.append("if (-not $edit) { $edit = $dlg.FindFirst([System.Windows.Automation.TreeScope]::Descendants, (New-Object System.Windows.Automation.PropertyCondition([System.Windows.Automation.AutomationElement]::ControlTypeProperty,[System.Windows.Automation.ControlType]::Edit))) }; ");
        ps.append("if (-not $edit) { Write-Output 'NO_FILENAME_INPUT'; exit 0 }; ");
        ps.append("$edit.SetFocus(); Start-Sleep -Milliseconds 120; ");
        ps.append("$vp = $null; ");
        ps.append("if ($edit.TryGetCurrentPattern([System.Windows.Automation.ValuePattern]::Pattern, [ref]$vp)) { ");
        ps.append("  $vp.SetValue(").append(ShellRunner.psQuote(validatedAbsolutePath)).append(") ");
        ps.append("} else { ");
        ps.append("  [System.Windows.Forms.Clipboard]::SetText(").append(ShellRunner.psQuote(validatedAbsolutePath)).append("); ");
        ps.append("  [System.Windows.Forms.SendKeys]::SendWait('^a^v'); ");
        ps.append("}; ");
        ps.append("Start-Sleep -Milliseconds 150; [System.Windows.Forms.SendKeys]::SendWait('{ENTER}'); ");
        ps.append("Write-Output 'UPLOAD_DIALOG_SUBMITTED'");

        ShellRunner.Result res = ShellRunner.powershell(ps.toString(), Duration.ofSeconds(12));
        String out = res.output() != null ? res.output().trim() : "";
        if (out.contains("NO_FILE_DIALOG")) {
            return "No active Windows File Upload ('Open') dialog was found. Click the portal's Upload/Attach Resume button first using click_ui_element, then call upload_resume_file.";
        }
        if (out.contains("UPLOAD_DIALOG_SUBMITTED")) {
            return "Selected and submitted file in Windows File Picker dialog: " + validatedAbsolutePath;
        }
        return "File dialog upload attempt result: " + out;
    }

    /**
     * Brings the Chrome window matching a title hint (e.g. "Gmail", "LinkedIn") to the foreground
     * so inspect_screen sees Chrome instead of Unigram or an IDE window.
     */
    public static boolean focusChromeWindow(String titleHint) {
        if (isTestMode()) return true;
        String hint = titleHint == null ? "" : titleHint.trim().toLowerCase(Locale.ROOT);
        String ps = "Add-Type -TypeDefinition 'using System; using System.Runtime.InteropServices; "
                + "public class JWin { [DllImport(\"user32.dll\")] public static extern bool ShowWindow(IntPtr h, int c); "
                + "[DllImport(\"user32.dll\")] public static extern bool SetForegroundWindow(IntPtr h); }'; "
                + "$procs = Get-Process -Name chrome -ErrorAction SilentlyContinue | Where-Object { $_.MainWindowHandle -ne 0 }; "
                + "if (-not $procs) { Write-Output 'NO_CHROME'; exit 0 }; "
                + "$hint = " + ShellRunner.psQuote(hint) + "; "
                + "$pick = $null; "
                + "if ($hint) { $pick = $procs | Where-Object { $_.MainWindowTitle.ToLower().Contains($hint) } | Select-Object -First 1 }; "
                + "if (-not $pick) { $pick = $procs | Where-Object { $_.MainWindowTitle.ToLower().Contains('gmail') -or $_.MainWindowTitle.ToLower().Contains('inbox') } | Select-Object -First 1 }; "
                + "if (-not $pick) { $pick = $procs | Select-Object -First 1 }; "
                + "[JWin]::ShowWindow($pick.MainWindowHandle, 9) | Out-Null; "
                + "[JWin]::SetForegroundWindow($pick.MainWindowHandle) | Out-Null; "
                + "Write-Output ('FOCUSED:' + $pick.MainWindowTitle)";
        ShellRunner.Result res = ShellRunner.powershell(ps, Duration.ofSeconds(4));
        return res.output() != null && res.output().contains("FOCUSED:");
    }
}
