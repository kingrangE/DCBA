"""Check the public practice API against an isolated, migrated local PostgreSQL server."""

from concurrent.futures import ThreadPoolExecutor
from http.cookiejar import CookieJar
import json
import os
import os
from urllib.error import HTTPError
from urllib.request import HTTPCookieProcessor, Request, build_opener
from uuid import uuid4

from app.postgres import connect


ORIGIN = os.environ.get("DCBA_PRACTICE_TEST_ORIGIN", "http://127.0.0.1:8080")


class Browser:
    def __init__(self, scenario="order-api-latency"):
        self.practice = f"/api/practice/{scenario}/"
        self.http = build_opener(HTTPCookieProcessor(CookieJar()))
        with self.http.open(ORIGIN + "/api/auth/csrf", timeout=10) as response:
            csrf = json.load(response)
        self.csrf = {csrf["headerName"]: csrf["token"]}

    def send(self, action, data=None, *, status=200, csrf=True, raw=None):
        expected = status if isinstance(status, tuple) else (status,)
        body = raw if raw is not None else json.dumps(data or {}).encode()
        headers = {"Content-Type": "application/json", **(self.csrf if csrf else {})}
        request = Request(ORIGIN + self.practice + action, body, headers)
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

        guest.send("start", {"campaign": campaign, "initialHypothesis": "invalid"}, status=400)
        with ThreadPoolExecutor(3) as pool:
            starts = list(pool.map(
                lambda initial: guest.send("start", {"campaign": campaign, "initialHypothesis": initial}),
                ("locks", "payment", "unsure"),
            ))
        assert all(result["started"] and result["debrief"] is None for result in starts)
        initial = starts[0]["initialHypothesis"]
        assert initial in ("locks", "payment", "unsure")
        assert all(result["initialHypothesis"] == initial for result in starts)
        assert guest.send("landing", {"campaign": campaign})["initialHypothesis"] == initial
        guest.send("debrief", status=409)
        guest.send("interest", status=409)
        guest.send("opinion", {"opinion": "합성 의견"}, status=409)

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
        other_guest.send("interest", {"attemptId": str(attempt_id)}, status=409)
        other_guest.send("opinion", {"attemptId": str(attempt_id), "opinion": "합성 의견"}, status=409)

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
        guest.send("opinion", {"opinion": "합성 의견"}, status=409)
        assert events(campaign) == {"landing_view": 1, "practice_start": 1, "answer_submitted": 1}

        viewed = guest.send("debrief")
        assert viewed["debriefViewed"] and guest.send("debrief") == viewed
        opinion = "합성 의견"
        guest.send("opinion", {"opinion": "a" * 281}, status=400)
        guest.send("opinion", {"opinion": "   "}, status=400)

        def stored_opinions(target_id):
            return database.execute(
                "SELECT opinion FROM practice_opinion WHERE attempt_id = %s", (target_id,)
            ).fetchall()

        def repeat(browser, action, data=None):
            with ThreadPoolExecutor(3) as pool:
                results = list(pool.map(lambda _: browser.send(action, data), range(3)))
            assert results[0] == results[1] == results[2]
            return results[0]

        opinion_only = repeat(guest, "opinion", {"opinion": opinion})
        assert opinion_only["opinionSubmitted"] and not opinion_only["interested"]
        assert "opinion" not in opinion_only
        assert stored_opinions(attempt_id) == [(opinion,)]
        assert events(campaign).get("next_case_interest", 0) == 0
        assert guest.send("landing", {"campaign": campaign}) == opinion_only
        other_guest.send("interest", {"attemptId": str(attempt_id)}, status=409)
        other_guest.send("opinion", {"attemptId": str(attempt_id), "opinion": "다른 의견"}, status=409)
        assert not other_guest.send("landing")["opinionSubmitted"]
        second_action = repeat(guest, "interest")
        assert second_action["interested"] and second_action["opinionSubmitted"]
        assert guest.send("opinion", {"opinion": "다른 의견"}) == second_action
        assert guest.send("landing", {"campaign": campaign}) == second_action
        assert stored_opinions(attempt_id) == [(opinion,)]

        second_campaign = campaign + "-second"
        other_guest.send("landing", {"campaign": second_campaign})
        other_guest.send("start", {"campaign": second_campaign})
        other_guest.send("submit", answer)
        other_guest.send("debrief")
        second_id, = database.execute(
            "SELECT participant_id FROM practice_events WHERE campaign = %s AND event = 'practice_start'",
            (second_campaign,),
        ).fetchone()
        interest_only = repeat(other_guest, "interest")
        assert interest_only["interested"] and not interest_only["opinionSubmitted"]
        assert stored_opinions(second_id) == []
        assert events(second_campaign)["next_case_interest"] == 1
        assert other_guest.send("landing", {"campaign": second_campaign}) == interest_only
        both = repeat(other_guest, "opinion", {"opinion": "관심 뒤 합성 의견"})
        assert both["interested"] and both["opinionSubmitted"]
        assert other_guest.send("landing", {"campaign": second_campaign}) == both
        assert stored_opinions(second_id) == [("관심 뒤 합성 의견",)]

        expected = {
            "landing_view": 1, "practice_start": 1, "answer_submitted": 1, "debrief_viewed": 1, "next_case_interest": 1
        }
        assert events(campaign) == events(second_campaign) == expected
        event_columns = database.execute("SELECT * FROM practice_events LIMIT 0").description
        assert [column.name for column in event_columns] == [
            "participant_id", "case_version", "campaign", "occurred_at", "event"
        ]

    print("PostgreSQL practice acceptance passed: session isolation, retries, concurrent limits, funnel separation, and independent interest/opinion")


def check_operations_room():
    campaign = "room-" + uuid4().hex[:12]
    guest = Browser("operations-room")
    report = {"hypothesis": "합성 기록에서 DB 잠금 대기를 확인했다.",
              "nextAction": "오래 열린 트랜잭션의 작업 상태를 확인한다.",
              "recovery": "p95, 잠금 대기, 오류율을 확인한다."}

    def objects(response):
        return {item["id"]: item for item in response["roomObjects"]}

    landing = guest.send("landing", {"campaign": campaign})
    assert not landing["started"] and landing["debrief"] is None
    assert all(item["detail"] is None for item in objects(landing).values())
    guest.send("start", {"campaign": campaign})
    guest.send("submit", report, status=409)
    guest.send("unlock", {"objectId": "drawer", "code": "4726"}, status=409)
    guest.send("unlock", {"objectId": "cabinet", "code": "6804"}, status=409)
    guest.send("clue", {"clueId": "locks"}, status=409)

    with ThreadPoolExecutor(2) as pool:
        list(pool.map(lambda key: guest.send("inspect", {"objectId": key}), ("briefing", "monitor")))
    examined = objects(guest.send("landing", {"campaign": campaign}))
    assert "ORD-17" in examined["briefing"]["detail"]
    assert "4726" in examined["monitor"]["detail"]
    assert examined["drawer"]["detail"] is None and examined["cabinet"]["detail"] is None
    guest.send("unlock", {"objectId": "drawer", "code": "3160"}, status=422)
    drawer = objects(guest.send("unlock", {"objectId": "drawer", "code": "4726"}))
    assert "세션 6027 → 세션 6804" in drawer["drawer"]["detail"] and drawer["cabinet"]["detail"] is None
    assert drawer["terminal"]["status"] == "locked"
    outsider = Browser("operations-room")
    assert objects(outsider.send("landing", {"campaign": campaign}))["drawer"]["detail"] is None
    outsider.send("unlock", {"objectId": "cabinet", "code": "6804"}, status=409)
    guest.send("unlock", {"objectId": "cabinet", "code": "6027"}, status=422)
    opened = guest.send("unlock", {"objectId": "cabinet", "code": "6804"})
    assert objects(opened)["terminal"]["status"] == "available"
    assert guest.send("unlock", {"objectId": "cabinet", "code": "6804"}) == opened
    assert guest.send("landing", {"campaign": campaign}) == opened
    final = guest.send("submit", report)
    assert final["debrief"] and not final["debriefViewed"] and final["answer"] == report
    guest.send("debrief")
    with connect(autocommit=True) as database:
        events = dict(database.execute(
            "SELECT event, count(*) FROM practice_events WHERE campaign = %s GROUP BY event", (campaign,)
        ).fetchall())
    assert events == {"landing_view": 2, "practice_start": 1, "answer_submitted": 1, "debrief_viewed": 1}
    print("Operations room passed: prerequisites, wrong codes, hidden records, restoration, and guest isolation")


if __name__ == "__main__":
    run()
    check_operations_room()
