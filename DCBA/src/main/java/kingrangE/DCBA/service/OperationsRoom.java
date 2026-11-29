package kingrangE.DCBA.service;

import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

final class OperationsRoom {
    static final String VERSION = "order-api-operations-room-v2";
    private static final int BRIEFING = 1;
    private static final int MONITOR = 2;
    private static final int DRAWER = 4;
    private static final int CABINET = 8;
    private static final int EXIT_EVIDENCE = 15;

    static final PracticeService.CaseDescription DESCRIPTION = new PracticeService.CaseDescription(
            VERSION, "잠긴 주문 운영실", 8, 0,
            "주문 API가 마비됐다. 흩어진 운영 기록을 연결해 두 잠금을 열고, 복구 단말에 사건 보고를 남기세요.",
            "14:06, 평소 180ms이던 주문 생성 API의 p95가 1.8초를 넘어섰습니다. 요청량은 평소와 비슷합니다.", List.of());

    private static final List<PracticeService.Explanation> REPORT = List.of(
            new PracticeService.Explanation("사건을 푼 경로",
                    "장애 알림과 추적 기록에서 같은 요청을 찾았습니다. 결제 호출이 아니라 DB 갱신 대기가 늦었고, 두 잠금 관계를 이어서 가장 앞에서 길을 막는 트랜잭션을 찾았습니다."),
            new PracticeService.Explanation("연결 풀이 기다린 이유",
                    "연결 풀 대기는 원인을 찾기 위한 신호입니다. 갱신을 기다리는 요청이 연결을 붙잡으면 풀이 밀릴 수 있습니다. 풀을 늘려도 같은 잠금에 걸린다면 기다리는 요청만 늘어납니다."),
            new PracticeService.Explanation("복구를 어떻게 확인할까요?",
                    "차단 트랜잭션의 작업 상태와 영향을 파악하고 담당자와 정상 종료 또는 롤백을 검토합니다. 비슷한 요청량에서 주문 API p95와 잠금 대기가 내려가고 주문 오류와 중복 처리 건수가 늘지 않는지 확인합니다."));

    static List<PracticeService.Explanation> report() {
        return REPORT;
    }

    static List<RoomObject> objects(int state) {
        return List.of(
                new RoomObject("briefing", "경보판", seen(state, BRIEFING) ? "inspected" : "available",
                        seen(state, BRIEFING) ? "14:06 장애 경보\n대표 요청: ORD-17\n주문 생성 요청이 완료되기 전에 타임아웃이 발생했습니다.\n\n당직 메모: 대표 요청의 DB 추적 번호로 잠금 기록함을 여세요." : null,
                        null),
                new RoomObject("monitor", "추적 모니터", seen(state, MONITOR) ? "inspected" : "available",
                        seen(state, MONITOR) ? "14:05  ORD-08  결제 95ms  DB 42ms   DB 추적 3160\n14:06  ORD-17  결제 92ms  DB 대기 1.6s  DB 추적 4726\n14:07  ORD-21  결제 88ms  DB 48ms   DB 추적 8053" : null,
                        null),
                new RoomObject("drawer", "잠금 기록함", seen(state, DRAWER) ? "inspected" : "locked",
                        seen(state, DRAWER) ? "DB 추적 4726 · 잠금 대기 스냅샷\n\n세션 7312 → 세션 6027이 가진 잠금을 기다림\n세션 6027 → 세션 6804가 가진 잠금을 기다림\n세션 6804 → 기다리는 잠금 없음 · 트랜잭션 유지 중\n\n대기 화살표는 기다리는 쪽에서 잠금을 쥔 쪽을 가리킵니다." : null,
                        state < 3 ? "먼저 경보판과 추적 모니터를 살펴보세요." : "경보에 적힌 대표 요청의 DB 추적 번호를 입력하세요."),
                new RoomObject("cabinet", "복구 매뉴얼 케이스", seen(state, CABINET) ? "inspected" : "locked",
                        seen(state, CABINET) ? "당직 매뉴얼 · 주문 장애\n\n차단 세션의 작업 담당자와 진행 상태를 먼저 확인합니다.\n완화 뒤에는 잠금 대기, 주문 API p95, 주문 오류와 중복 처리 건수를 봅니다.\n\n복구 단말에서 원인과 확인할 근거, 다음 조치, 정상화 기준을 보고하세요." : null,
                        state < 7 ? "잠금 기록함을 열면 대기 관계를 찾을 수 있어요." : "대기 화살표를 끝까지 따라가 먼저 다른 세션을 막고 있는 세션 번호를 입력하세요."),
                new RoomObject("terminal", "복구 단말", state == EXIT_EVIDENCE ? "available" : "locked", null,
                        "복구 매뉴얼 케이스를 열면 복구 단말에서 보고할 수 있어요."));
    }

    static int inspect(int state, String objectId) {
        if ("briefing".equals(objectId)) return state | BRIEFING;
        if ("monitor".equals(objectId)) return state | MONITOR;
        throw new IllegalArgumentException("조사할 물건을 골라 주세요.");
    }

    static int unlock(int state, String objectId, String code) {
        if ("drawer".equals(objectId)) {
            if (seen(state, DRAWER)) return state;
            if ((state & (BRIEFING | MONITOR)) != (BRIEFING | MONITOR)) {
                throw conflict("경보판과 추적 모니터를 먼저 확인해 주세요.");
            }
            if (!"4726".equals(code)) throw wrongCode();
            return state | DRAWER;
        }
        if ("cabinet".equals(objectId)) {
            if (seen(state, CABINET)) return state;
            if (!seen(state, DRAWER)) throw conflict("잠금 기록함의 대기 관계부터 확인해 주세요.");
            if (!"6804".equals(code)) throw wrongCode();
            return state | CABINET;
        }
        throw new IllegalArgumentException("열 수 있는 잠금 장치를 골라 주세요.");
    }

    static boolean canReport(int state) {
        return state == EXIT_EVIDENCE;
    }

    private static boolean seen(int state, int flag) {
        return (state & flag) != 0;
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    private static ResponseStatusException wrongCode() {
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "잠금이 열리지 않았어요. 조사 기록을 다시 확인해 보세요.");
    }

    record RoomObject(String id, String label, String status, String detail, String guidance) {}

    private OperationsRoom() {}
}
