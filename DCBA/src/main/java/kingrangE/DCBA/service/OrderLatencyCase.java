package kingrangE.DCBA.service;

import java.util.List;

final class OrderLatencyCase {
    static final String VERSION = "order-api-latency-v1";
    static final int CLUE_LIMIT = 2;
    static final PracticeService.CaseDescription DESCRIPTION = new PracticeService.CaseDescription(
            VERSION, "주문 API가 10배 느려졌습니다", 5, CLUE_LIMIT,
            "주문 생성이 지연되고 있습니다. 단서 두 개로 원인을 좁히고, 다음 행동을 결정해 보세요.",
            "주문 생성 API의 p95 응답 시간이 180ms에서 1.8초로 늘었습니다. 요청률은 평소와 비슷합니다. 서비스를 재시작하면 처리 중인 주문에 영향을 줄 수 있습니다.",
            List.of(new PracticeService.Hypothesis("locks", "DB 잠금"), new PracticeService.Hypothesis("payment", "외부 결제 지연"),
                    new PracticeService.Hypothesis("pool", "연결 풀 부족"), new PracticeService.Hypothesis("unsure", "아직 모르겠어요")));
    static final List<Evidence> EVIDENCE = List.of(
            new Evidence("pool", "연결 풀", "활성 연결이 상한에 가까워졌고 연결을 빌리기까지 걸리는 시간이 늘었습니다. 이 수치만으로는 연결 수가 부족한지, 기존 요청이 연결을 오래 붙잡고 있는지 알 수 없습니다."),
            new Evidence("locks", "DB 잠금과 트랜잭션", "DB의 잠금 대기 목록에서 4분 전 열린 트랜잭션 하나가 아직 커밋되지 않았습니다. 이 트랜잭션이 잠근 행을 갱신하려는 주문 요청이 뒤에 줄지어 기다리고 있습니다."),
            new Evidence("traces", "요청 추적", "느린 주문 요청에서 결제 호출 시간은 평소와 비슷합니다. 늘어난 시간은 요청 추적에서 주문 행을 갱신하는 DB 구간에 모여 있습니다. 추적만으로는 그 구간이 무엇을 기다리는지 확정할 수 없습니다."));
    static final List<PracticeService.Explanation> DEBRIEF = List.of(
            new PracticeService.Explanation("풀 대기는 추가 조사 신호", "풀 대기가 늘었다면 먼저 연결을 오래 점유하는 쿼리와 잠금 대기를 확인합니다. 연결 수부터 늘리면 같은 잠금을 기다리는 요청만 늘어날 수 있습니다."),
            new PracticeService.Explanation("무엇이 주문 갱신을 막고 있나요?", "DB 잠금 대기 목록에서 대기 중인 주문 갱신이 어느 트랜잭션에 막혔는지 맞춰 봅니다. 오래 열린 트랜잭션이 같은 행의 잠금을 쥐고 있고 느린 요청도 갱신 구간에서 막혔다면 잠금이 유력합니다. 요청 추적에서 결제가 정상인 점도 조사 범위를 좁혀 줍니다."),
            new PracticeService.Explanation("안전한 완화와 정상화 확인", "차단 트랜잭션의 작업과 주문 영향을 먼저 확인하고 담당자와 정상 종료나 롤백을 검토합니다. 중단이 필요하다면 주문 상태와 재처리의 중복 가능성을 확인한 뒤 승인된 절차로 차단 세션만 대상으로 삼습니다. 비슷한 요청률에서 잠금 대기와 주문 p95가 평소 수준으로 내려가고 오류와 중복 주문이 늘지 않는지 확인합니다."));

    record Evidence(String id, String title, String detail) {}

    private OrderLatencyCase() {}
}
