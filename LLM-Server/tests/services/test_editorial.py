import json
import sqlite3
from contextlib import nullcontext
from datetime import datetime
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import Mock

import pytest

from app.editorial import BAD_TERMS, SEOUL, Manuscript, prepare, publish_hourly
from app.models.exercise import Subject

SEEDS = json.loads((Path(__file__).resolve().parents[2] / "migrations/reviewed_guides.json").read_text())


def article():
    keys = ("title", "summary", "body", "mechanism", "scenario_key")
    seed = {key: SEEDS[0][key] for key in keys}
    seed["body"] = seed["body"].split("## PostgreSQL 공식")[0].strip()
    return seed


def writer(results):
    client = Mock()
    client.generate.side_effect = [json.dumps(result, ensure_ascii=False) for result in results]
    return client


def test_all_subjects_have_an_edited_seed_and_transfer_problem():
    assert set(item["subject"] for item in SEEDS) == set(Subject)
    assert len({item["scenario_key"] for item in SEEDS}) == len(SEEDS)
    for item in SEEDS:
        assert item["question"] in item["body"]
        assert item["previous_answer"] in item["body"]
        assert [line for line in item["answer"].splitlines() if line.startswith("##### ")] == [
            "##### 선택 근거",
            "##### 운영 시 주의점",
            "##### 이 문제를 풀기 위해 알아야 할 개념",
        ]
        assert not BAD_TERMS.search(item["answer"])
        assert not BAD_TERMS.search(item["body"])
        assert "https://" in item["body"]


def test_only_revised_and_reviewed_guides_pass():
    revised = article()
    draft = {**revised, "body": revised["body"] + " 다음에는 더 알아보도록 하겠습니다."}
    passed = {"accepted": True, "reason": "근거와 실습이 일치한다."}
    archive = [{"exercise_id": 22, "scenario_key": "disk-full", "mechanism": "디스크 여유 공간을 확인한다."}]
    assert prepare(writer([draft, revised, passed, passed]), {}, archive).body == revised["body"]
    with pytest.raises(ValueError, match="기발행"):
        prepare(writer([draft, revised, passed, {"accepted": False, "reason": "원인과 판단이 같다."}]), {}, archive)
    with pytest.raises(ValueError, match="바뀌지"):
        prepare(writer([draft, draft, draft]), {}, archive)
    with pytest.raises(ValueError, match="기술 검토"):
        prepare(writer([draft, revised, {"accepted": False, "reason": "문제와 원고의 내용이 다르다."}]), {}, [])
    with pytest.raises(ValueError, match="용어"):
        prepare(writer([draft, {**revised, "body": revised["body"] + "죽은 잠금"}]), {}, [])


def test_unchanged_first_rewrite_gets_another_edit_before_review():
    revised = article()
    draft = {**revised, "body": revised["body"] + " 다음에는 더 알아보도록 하겠습니다."}
    client = writer([draft, draft, revised, {"accepted": True, "reason": "근거와 실습이 일치한다."}])
    assert prepare(client, {}, []).body == revised["body"]
    assert [call.kwargs["timeout"] for call in client.generate.call_args_list] == [90, 60, 60, 60]
    assert "첫 퇴고에서 본문이 그대로 반환됐다" in client.generate.call_args_list[2].args[0][0]["content"]

@pytest.fixture
def editorial_database():
    with sqlite3.connect(":memory:") as db:
        db.row_factory = sqlite3.Row
        db.executescript("""
            CREATE TABLE exercise (id INT PRIMARY KEY, subject TEXT, question TEXT, answer TEXT);
            CREATE TABLE reviewed_guide (
              exercise_id INT PRIMARY KEY, scenario_key TEXT UNIQUE, mechanism TEXT, title TEXT,
              summary TEXT, body TEXT, automatic_slot INT UNIQUE
            );
            INSERT INTO exercise VALUES
              (1, 'DATABASE', '문제 1', '해설 1'),
              (2, 'DATABASE', '문제 2', '해설 2'),
              (3, 'OPERATING_SYSTEM', '문제 3', '해설 3'),
              (4, 'OPERATING_SYSTEM', '문제 4', '해설 4');
        """)
        underlying = db.cursor()
        cursor = EditorialCursor(underlying)
        connection = SimpleNamespace(cursor=lambda: nullcontext(cursor), close=lambda: None)
        yield db, SimpleNamespace(postgres=True, get_connection=lambda: connection,
                                  generation_lock=lambda: nullcontext(connection))
    db.close()


class EditorialCursor:
    def __init__(self, cursor):
        self.cursor = cursor

    def execute(self, sql, params=()):
        return self.cursor.execute(sql.replace("%s", "?"), params)

    def fetchone(self):
        return self.cursor.fetchone()

    def fetchall(self):
        return self.cursor.fetchall()

    @property
    def rowcount(self):
        return self.cursor.rowcount


def test_hourly_publication_prioritizes_uncovered_subject_and_retries(editorial_database, mocker):
    db, repo = editorial_database
    clock = datetime(2026, 12, 6, 8, 10, tzinfo=SEOUL).timestamp()
    mocker.patch("app.editorial.time.time", return_value=clock)
    slot = int(clock) // 3600
    db.execute("""INSERT INTO reviewed_guide (exercise_id, scenario_key, automatic_slot)
                  VALUES (1, 'older-incident', ?)""", (slot - 1,))
    tried = []

    def edit(_client, exercise, _archive, *, deadline):
        tried.append((exercise["id"], exercise["subject"]))
        assert deadline == (slot + 1) * 3600
        if len(tried) == 1:
            raise ValueError("검수 반려")
        return Manuscript.model_validate(article())

    mocker.patch("app.editorial.prepare", side_effect=edit)
    rejected = set()
    assert publish_hourly(repo, None, slot=slot, paused=lambda: False, attempted=rejected) is True
    assert [subject for _, subject in tried] == ["OPERATING_SYSTEM", "OPERATING_SYSTEM"]
    assert tried[0][0] != tried[1][0]
    assert rejected == {tried[0][0]}
    assert len(db.execute("SELECT * FROM reviewed_guide WHERE automatic_slot = ?", (slot,)).fetchall()) == 1
    assert publish_hourly(repo, None, slot=slot, paused=lambda: False, attempted=rejected) is False
    assert len(tried) == 2


def test_hourly_publication_checks_pause_again_before_insert(editorial_database, mocker):
    db, repo = editorial_database
    clock = datetime(2026, 12, 6, 0, 10, tzinfo=SEOUL).timestamp()
    mocker.patch("app.editorial.time.time", return_value=clock)
    mocker.patch("app.editorial.prepare", return_value=Manuscript.model_validate(article()))
    assert publish_hourly(repo, None, slot=int(clock) // 3600,
                          paused=Mock(side_effect=[False, True]), attempted=set()) is False
    assert len(db.execute("SELECT * FROM reviewed_guide").fetchall()) == 0
