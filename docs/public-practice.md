# 공개 체험 집계와 검증

공개 경로는 `/practice/order-api-latency`이며 PostgreSQL 프로필에서 동작한다. 교내 채널을 구분할 때는 `?campaign=campus-board`처럼 코드 하나만 붙인다. 캠페인 코드는 영문 소문자나 숫자로 시작하고 영문 소문자, 숫자, 밑줄, 하이픈을 최대 32자까지 쓴다. 누락되거나 형식에 맞지 않으면 미분류로 집계한다. [GitHub #68](https://github.com/kingrangE/DCBA/issues/68) · [제품 방향](product-direction.md)

## 운영 집계

운영 권한이 있는 PostgreSQL 연결에서 `practice_events`를 조회한다. 조회할 기간을 교내 시간 기준으로 설정하고 원시 건수와 분모를 같이 본다. 예시에는 시작일을 포함하고 종료일을 제외한다.

```sql
SELECT (occurred_at AT TIME ZONE 'Asia/Seoul')::date AS day,
       case_version,
       coalesce(nullif(campaign, ''), '미분류') AS campaign,
       count(*) FILTER (WHERE event = 'landing_view') AS landings,
       count(*) FILTER (WHERE event = 'practice_start') AS starts,
       count(*) FILTER (WHERE event = 'answer_submitted') AS submissions,
       count(*) FILTER (WHERE event = 'debrief_viewed') AS debriefs,
       count(*) FILTER (WHERE event = 'next_case_interest') AS interests
FROM practice_events
WHERE occurred_at >= ('2026-11-29 00:00 Asia/Seoul')::timestamptz
  AND occurred_at <  ('2026-12-06 00:00 Asia/Seoul')::timestamptz
GROUP BY 1, 2, 3
ORDER BY 1, 2, 3;
```

| 단계 | 집계 기준 | 분모 |
| --- | --- | --- |
| 방문 | 같은 브라우저 세션·사례 버전·캠페인 조합의 첫 공개 페이지 도달 | 원시 건수 |
| 시작 | 같은 세션·사례 버전의 첫 시작 확정. 시작할 때 연 링크의 캠페인을 이후 단계에 적용 | 방문 |
| 제출 | 시도마다 최초 답안 제출 확정 | 시작 |
| 해설 도달 | 해설 제목의 절반 이상이 활성 탭의 화면에 들어온 뒤 서버에 처음 기록된 시도 | 제출 |
| 다음 사례 관심 | 해설을 본 뒤 관심 표시를 처음 확정한 시도 | 해설 도달 |

날짜별 건수는 각 행동이 일어난 날에 귀속된다. 자정을 넘긴 시도가 있을 수 있으므로 같은 날짜의 건수를 나눈 값은 해당 날짜에 시작한 사람의 전환율과 다를 수 있다. 시도 기준 전환율은 시작일의 시도 식별자로 이후 단계를 묶어서 계산한다. 캠페인별 방문 합계에는 여러 캠페인 링크를 연 세션이 각각 포함된다. 이 집계는 교내 홍보 게시물의 노출 수를 포함하지 않는다.

집계 뷰에는 단계, 발생 시각, 사례 버전, 캠페인 코드, 가명 식별자만 있다. 답안은 체험 진행에, 선택 의견은 별도 테이블에 저장한다. 의견은 시도당 한 건, 280자까지 받는다. 복원은 같은 브라우저의 활성 서버 세션에 적용된다. 쿠키를 지우거나 로그아웃하거나 서버 세션이 만료되면 기존 체험을 이어 열 수 없다.

공개 POST 본문은 Spring과 Nginx에서 각각 16 KiB로 제한한다. Spring의 분당 180회 제한은 애플리케이션이 직접 보는 연결 주소에 적용되므로, 프록시 뒤에서는 같은 한도를 공유할 수 있다. 유입을 늘리거나 인스턴스를 늘리기 전에 실제 운영 경계에서 분산과 한도를 확인할 필요가 있다.

## 검증 방법과 결과

- 로컬 PostgreSQL 17에서 기존 마이그레이션 실행기로 빈 DB에 001–003을 적용했다. 별도 DB에는 001–002와 합성 문제를 넣고 003을 적용했다. 두 DB에서 실행기를 다시 돌려 버전 3이 한 번만 기록되고 기존 합성 문제가 남아 있음을 확인했다.
- 격리된 로컬 PostgreSQL과 `prod,postgres` Spring을 포트 8080에서 실행한 뒤 저장소 루트에서 `PYTHONPATH=LLM-Server python scripts/test_public_practice.py`를 실행한다. Python 환경에 `psycopg`가 필요하고 `POSTGRES_HOST`는 루프백으로 설정한다. 이 검사는 합성 방문과 시도를 저장한다. 세션 격리, CSRF, 본문·입력 길이 제한, 시작과 단서와 제출의 동시 요청, 캠페인 분리, 해설 집계 순서, 의견 한 건 제한을 확인했다.
- 로컬 Spring·Vite·Chrome에서 320 CSS px 터치 환경으로 직접 접속, 시작, 단서 복원, 제출 요청 실패 후 입력 보존과 재시도, 해설, 의견, 최종 상태 복원을 확인했다. 데스크톱에서는 키보드로 시작해 단서를 열고 닫은 뒤 답안과 관심을 제출했다. 화면 아래에 해설이 로드돼도 집계가 늘지 않고, 해설이 화면에 들어온 뒤에 기록되는지 확인했다. 320 CSS px에서 글자 크기를 200%로 설정해 가로 넘침 여부를 확인했다. 같은 환경에서 기존 회원가입, 로그인, 문제 풀, 저장, 저장 문제 복습 진입도 확인했다.
- 프런트 테스트와 빌드, MariaDB·Redis를 연결한 기본 Gradle 테스트, Nginx 설정 구문 검사를 통과했다. 별도로 MariaDB 검색 인덱스 통합 테스트와 PostgreSQL 전환·롤백 리허설을 통과했다.

실제 교내 학습자의 시작률, 기본 해설 도달률, 다음 사례 관심, 실제 체험 시간은 아직 관찰하지 않았다. 첫 참가자의 화면 사용과 의견을 함께 보고, 새로운 상황에서 근거와 정상화 기준을 설명할 수 있는지는 따로 확인한다. 운영 프록시와 실제 휴대폰에서의 확인도 출시 검증에 남아 있다.
