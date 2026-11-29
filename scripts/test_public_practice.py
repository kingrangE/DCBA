"""Check the public practice API against an isolated, migrated local PostgreSQL server."""

from concurrent.futures import ThreadPoolExecutor
from http.cookiejar import CookieJar
import json
import os
from urllib.error import HTTPError
from urllib.request import HTTPCookieProcessor, Request, build_opener
from uuid import uuid4

from app.postgres import connect


ORIGIN = "http://127.0.0.1:8080"
PRACTICE = "/api/practice/order-api-latency/"


class Browser:
    def __init__(self):
        self.http = build_opener(HTTPCookieProcessor(CookieJar()))
        with self.http.open(ORIGIN + "/api/auth/csrf", timeout=10) as response:
            csrf = json.load(response)
        self.csrf = {csrf["headerName"]: csrf["token"]}

    def send(self, action, data=None, *, status=200, csrf=True, raw=None):
        expected = status if isinstance(status, tuple) else (status,)
        body = raw if raw is not None else json.dumps(data or {}).encode()
        headers = {"Content-Type": "application/json", **(self.csrf if csrf else {})}
        request = Request(ORIGIN + PRACTICE + action, body, headers)
        try:
            with self.http.open(request, timeout=10) as response:
                assert response.status in expected, (action, response.status, status)
                assert "no-store" in response.headers["Cache-Control"]
                return json.load(response)
        except HTTPError as response:
            assert response.code in expected, (action, response.code, status, response.read())


def run():
    assert os.environ.get("POSTGRES_HOST") in {"127.0.0.1", "::1", "localhost"}, "Use an isolated local database"
    campaign = "fixture-" + uuid4().hex[:16]
    with connect(autocommit=True) as database:
        def events(code):
            return dict(database.execute(
                "SELECT event, count(*) FROM practice_events WHERE campaign = %s GROUP BY event", (code,)
            ).fetchall())

        unknown_before = events("").get("landing_view", 0)
        guest = Browser()
        guest.send("landing", csrf=False, status=403)
        guest.send("start", {"campaign": campaign}, status=409)
        guest.send("landing", {"campaign": "invalid campaign fixture"})
        assert events("").get("landing_view", 0) == unknown_before + 1
        landing = guest.send("landing", {"campaign": campaign})
        assert landing["scenario"]["version"] == "order-api-latency-v1"
        assert not landing["started"] and landing["debrief"] is None
        assert all(clue["detail"] is None for clue in landing["clues"])
        assert guest.send("landing", {"campaign": campaign}) == landing
        assert events(campaign) == {"landing_view": 1}

        with ThreadPoolExecutor(3) as pool:
            starts = list(pool.map(lambda _: guest.send("start", {"campaign": campaign}), range(3)))
        assert all(result["started"] and result["debrief"] is None for result in starts)
        guest.send("debrief", status=409)
        guest.send("interest", status=409)

        def open_clue(clue_id):
            return guest.send("clue", {"clueId": clue_id}, status=(200, 409)) is not None

        with ThreadPoolExecutor(3) as pool:
            results = list(pool.map(open_clue, ("pool", "locks", "traces")))
        assert results.count(True) == 2
        resumed = guest.send("landing", {"campaign": campaign})
        opened = [clue["id"] for clue in resumed["clues"] if clue["detail"]]
        unopened, = [clue["id"] for clue in resumed["clues"] if not clue["detail"]]
        assert len(opened) == 2 and resumed["remainingClues"] == 0
        assert guest.send("clue", {"clueId": opened[0]}) == resumed
        guest.send("clue", {"clueId": unopened}, status=409)
        guest.send("clue", {"clueId": "unknown"}, status=400)

        attempt_id, = database.execute(
            "SELECT participant_id FROM practice_events WHERE campaign = %s AND event = 'practice_start'", (campaign,)
        ).fetchone()
        other_guest = Browser()
        other = other_guest.send("landing", {"attemptId": str(attempt_id)})
        assert not other["started"] and other["debrief"] is None
        assert all(clue["detail"] is None for clue in other["clues"])
        other_guest.send("clue", {"attemptId": str(attempt_id), "clueId": unopened}, status=409)

        guest.send("submit", {"hypothesis": 42}, status=400)
        guest.send("submit", raw=b" " * 16384 + b"{}", status=413)
        hypothesis = "합성 답안 가설"
        answer = {"hypothesis": hypothesis, "nextAction": "대기 관계 확인", "recovery": "p95와 오류율 확인"}
        guest.send("submit", {**answer, "hypothesis": "a" * 801}, status=400)
        alternate = {**answer, "hypothesis": "동시 요청 합성 답안"}
        with ThreadPoolExecutor(2) as pool:
            first, second = pool.map(lambda data: guest.send("submit", data), (answer, alternate))
        assert first == second
        assert first["answer"] in (answer, alternate)
        assert first["debrief"] and not first["debriefViewed"]
        assert guest.send("landing", {"campaign": campaign}) == first
        assert all(clue["detail"] is None for clue in first["clues"] if clue["id"] == unopened)
        guest.send("clue", {"clueId": unopened}, status=409)
        guest.send("interest", status=409)
        assert events(campaign) == {"landing_view": 1, "practice_start": 1, "answer_submitted": 1}

        viewed = guest.send("debrief")
        assert viewed["debriefViewed"] and guest.send("debrief") == viewed
        opinion = "합성 의견"
        guest.send("interest", {"opinion": "a" * 281}, status=400)
        interest = guest.send("interest", {"opinion": opinion})
        assert interest["interested"] and guest.send("interest", {"opinion": "다른 의견"}) == interest
        assert database.execute(
            "SELECT opinion FROM practice_opinion WHERE attempt_id = %s", (attempt_id,)
        ).fetchone() == (opinion,)
        assert events(campaign) == {
            "landing_view": 1, "practice_start": 1, "answer_submitted": 1, "debrief_viewed": 1, "next_case_interest": 1
        }
        event_columns = database.execute("SELECT * FROM practice_events LIMIT 0").description
        assert [column.name for column in event_columns] == [
            "participant_id", "case_version", "campaign", "occurred_at", "event"
        ]

    print("PostgreSQL practice acceptance passed: session isolation, retries, concurrent limits, and funnel separation")


if __name__ == "__main__":
    run()
