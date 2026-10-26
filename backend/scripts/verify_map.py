import re, os

with open("data/intent_labels_expected.txt", "r", encoding="utf-8") as f:
    expected = set(l.strip() for l in f if l.strip())

with open("src/main/java/chatbot/ChatEngine.java", "r", encoding="utf-8") as f:
    code = f.readlines()

with open("docs/chat-engine-map.md", "r", encoding="utf-8") as f:
    map_lines = [l for l in f if l.startswith("|") and not l.startswith("| #") and not l.startswith("|---")]

mismatches, order_violations, covered_in_map = [], [], set()
prev_start = 0

for row in map_lines:
    cols = [c.strip() for c in row.split("|")[1:-1]]
    num, lrange, name, labels_col = cols[0], cols[1], cols[2], cols[3]

    if "Handler" in lrange:
        hname = lrange.replace(".java", "").strip()
        hpath = f"src/main/java/chatbot/chat/{hname}.java"
        if os.path.exists(hpath):
            with open(hpath, "r", encoding="utf-8") as hf:
                block_text = hf.read()
        else:
            block_text = ""
    else:
        m = re.match(r"L(\d+)-L(\d+)", lrange)
        start, end = int(m.group(1)), int(m.group(2))
        if start < prev_start:
            order_violations.append(f"Block {num} ({lrange}) out of order: start {start} < previous start {prev_start}")
        prev_start = start
        block_text = "".join(code[start-1:end])

    literals = set(re.findall(r'"([a-zA-Z0-9_]+)"', block_text))
    map_labels = [l.strip("` ") for l in labels_col.split(",") if l.strip("` ") and not l.strip("` ").startswith("*") and l.strip("` ") != "<csv_intents>"]
    for ml in map_labels:
        if ml not in literals:
            mismatches.append(f"Block {num} ({lrange}): map label '{ml}' not found as literal in code range")
        if ml in expected:
            covered_in_map.add(ml)

with open("data/intents.csv", "r", encoding="utf-8") as f:
    csv_labels = set(l.split(",")[0].strip() for l in f.read().splitlines()[1:] if l.strip())

unmapped = expected - (covered_in_map | csv_labels)
print(f"Mechanical Check: mismatches={len(mismatches)}, order_violations={len(order_violations)}, unmapped={len(unmapped)}, total_verified={len(covered_in_map)} code + {len(csv_labels)} csv = {len(expected)} expected")
if mismatches or order_violations or unmapped:
    for m in mismatches: print(f"  [MISMATCH] {m}")
    for o in order_violations: print(f"  [ORDER_VIOLATION] {o}")
    for u in unmapped: print(f"  [UNMAPPED] {u}")
    raise SystemExit(1)
