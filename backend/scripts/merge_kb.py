import json, io, sys, pathlib

root = pathlib.Path(__file__).resolve().parents[1]
content_path = root / "src/main/resources/seed/content.json"
kb2_path = root / "src/main/resources/seed/kb_v2.json"

content = json.loads(content_path.read_text(encoding="utf-8"))
kb2 = json.loads(kb2_path.read_text(encoding="utf-8"))

new_kb = []
# keep course assessment entries (non-knowledge-point overviews)
for item in content["kb"]:
    title = item["title"]
    if "考核" in title or "说明" in title or "总览" in title:
        new_kb.append(item)
new_kb.extend(kb2)

content["kb"] = new_kb
content_path.write_text(json.dumps(content, ensure_ascii=False, indent=2), encoding="utf-8")
print("kb entries:", len(new_kb), "chars:", sum(len(i["content"]) for i in new_kb))
for i in new_kb[:3]:
    print(" -", i["courseIdx"], i["title"])
