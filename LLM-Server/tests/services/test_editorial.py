import json
from pathlib import Path
from unittest.mock import Mock

import pytest

from app.editorial import BAD_TERMS, prepare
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
        prepare(writer([draft, draft]), {}, archive)
    with pytest.raises(ValueError, match="기술 검토"):
        prepare(writer([draft, revised, {"accepted": False, "reason": "문제와 원고의 내용이 다르다."}]), {}, [])
    with pytest.raises(ValueError, match="용어"):
        prepare(writer([draft, {**revised, "body": revised["body"] + "죽은 잠금"}]), {}, [])
