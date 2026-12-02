param(
    [string]$Action = "play_pause",
    [int]$Value = 50,
    [string]$Query = ""
)

$ws = New-Object -ComObject WScript.Shell

switch ($Action) {
    "play_pause" {
        $ws.SendKeys([char]179)
        Write-Output "{\"action\":\"play_pause\",\"success\":true}"
    }
    "next" {
        $ws.SendKeys([char]176)
        Write-Output "{\"action\":\"next_track\",\"success\":true}"
    }
    "prev" {
        $ws.SendKeys([char]177)
        Write-Output "{\"action\":\"prev_track\",\"success\":true}"
    }
    "mute" {
        $ws.SendKeys([char]173)
        Write-Output "{\"action\":\"mute_toggle\",\"success\":true}"
    }
    "volume_up" {
        1..5 | ForEach-Object { $ws.SendKeys([char]175) }
        Write-Output "{\"action\":\"volume_up\",\"success\":true}"
    }
    "volume_down" {
        1..5 | ForEach-Object { $ws.SendKeys([char]174) }
        Write-Output "{\"action\":\"volume_down\",\"success\":true}"
    }
    "set_volume" {
        # Reset to 0 then increment to desired percentage (each step is 2%)
        $targetSteps = [Math]::Max(0, [Math]::Min(50, [Math]::Round($Value / 2)))
        1..50 | ForEach-Object { $ws.SendKeys([char]174) }
        if ($targetSteps -gt 0) {
            1..$targetSteps | ForEach-Object { $ws.SendKeys([char]175) }
        }
        Write-Output "{\"action\":\"set_volume\",\"target\":$Value,\"steps\":$targetSteps,\"success\":true}"
    }
    "spotify" {
        if ($Query) {
            $encoded = [Uri]::EscapeDataString($Query)
            Start-Process "spotify:search:$encoded"
            Write-Output "{\"action\":\"spotify_search\",\"query\":\"$Query\",\"success\":true}"
        } else {
            Start-Process "spotify:"
            Write-Output "{\"action\":\"spotify_open\",\"success\":true}"
        }
    }
    default {
        Write-Output "{\"error\":\"Unknown action $Action\"}"
    }
}
