"""Install curated, edited cases together with their problem-pool exercises."""
import json
from pathlib import Path


def install_guides(cursor, postgres):
    seed = Path(__file__).resolve().parents[1] / "migrations/reviewed_guides.json"
    for item in json.loads(seed.read_text(encoding="utf-8")):
        cursor.execute("SELECT 1 FROM guide_seed_receipt WHERE scenario_key = %s", (item["scenario_key"],))
        if cursor.fetchone():
            continue
        # A receipt survives an administrator deleting its exercise. It travels with the catalogue on cutover.
        cursor.execute("INSERT INTO guide_seed_receipt (scenario_key) VALUES (%s)", (item["scenario_key"],))
        cursor.execute("SELECT id, answer FROM exercise WHERE subject = %s AND question = %s ORDER BY id LIMIT 1",
                       (item["subject"], item["question"]))
        existing = cursor.fetchone()
        if existing:
            if existing[1] != item["answer"]:
                continue
            exercise_id = existing[0]
            cursor.execute("SELECT 1 FROM reviewed_guide WHERE exercise_id = %s", (exercise_id,))
            if cursor.fetchone():
                continue
        else:
            sql = "INSERT INTO exercise (subject, level, question, answer, created_at) VALUES (%s,%s,%s,%s,CURRENT_TIMESTAMP)"
            cursor.execute(sql + (" RETURNING id" if postgres else ""),
                           (item["subject"], "MEDIUM", item["question"], item["answer"]))
            exercise_id = cursor.fetchone()[0] if postgres else cursor.lastrowid
        cursor.execute("""INSERT INTO reviewed_guide (exercise_id, scenario_key, mechanism, title, summary, body)
                          VALUES (%s,%s,%s,%s,%s,%s)""",
                       (exercise_id, *(item[key] for key in ("scenario_key", "mechanism", "title", "summary", "body"))))
