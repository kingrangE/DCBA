package kingrangE.DCBA.controller;

import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.UUID;
import kingrangE.DCBA.service.PracticeService;
import kingrangE.DCBA.service.PracticeService.Answer;
import kingrangE.DCBA.service.PracticeService.Progress;
import kingrangE.DCBA.service.PracticeService.Scenario;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.WebUtils;

@RestController
@RequestMapping("/api/practice/{caseKey}")
@ConditionalOnProperty(name = "dcba.database.postgres", havingValue = "true")
public class PracticeController {
    private static final String OWNER = PracticeController.class.getName() + ".owner";
    private static final int MAX_BODY_BYTES = 16 * 1024;
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();
    private final PracticeService practice;

    public PracticeController(PracticeService practice) {
        this.practice = practice;
    }

    @PostMapping(path = "/{action}", consumes = "application/json")
    public ResponseEntity<Progress> advance(@PathVariable String caseKey, @PathVariable String action,
                                            HttpServletRequest request) throws IOException {
        Scenario scenario = switch (caseKey) {
            case "order-api-latency" -> Scenario.EXERCISE;
            case "operations-room" -> Scenario.ROOM;
            default -> throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        };
        JsonNode body = readBody(request);
        HttpSession session = request.getSession(false);
        UUID owner = owner(session, action.equals("landing"));
        Progress progress = switch (action) {
            case "landing" -> practice.visit(owner, scenario, text(body, "campaign"));
            case "start" -> practice.start(owner, scenario, text(body, "campaign"), text(body, "initialHypothesis"));
            case "clue" -> practice.open(owner, scenario, text(body, "clueId"));
            case "inspect", "unlock" -> {
                if (scenario != Scenario.ROOM) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
                yield practice.investigateRoom(owner, text(body, "objectId"), text(body, "code"), action.equals("unlock"));
            }
            case "submit" -> practice.submit(owner, scenario,
                    new Answer(text(body, "hypothesis"), text(body, "nextAction"), text(body, "recovery")));
            case "debrief" -> practice.debrief(owner, scenario);
            case "interest" -> practice.interest(owner, scenario);
            case "opinion" -> practice.opinion(owner, scenario, text(body, "opinion"));
            default -> throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        };
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(progress);
    }

    private static UUID owner(HttpSession session, boolean landing) {
        if (session != null) {
            if (!landing && session.getAttribute(OWNER) instanceof UUID owner) return owner;
            if (landing) {
                synchronized (WebUtils.getSessionMutex(session)) {
                    if (session.getAttribute(OWNER) instanceof UUID owner) return owner;
                    UUID owner = UUID.randomUUID();
                    session.setAttribute(OWNER, owner);
                    return owner;
                }
            }
        }
        throw new ResponseStatusException(HttpStatus.CONFLICT, "체험을 다시 불러온 뒤 시도해 주세요.");
    }

    private static JsonNode readBody(HttpServletRequest request) throws IOException {
        if (request.getContentLengthLong() > MAX_BODY_BYTES) throw bodyTooLarge();
        byte[] bytes = request.getInputStream().readNBytes(MAX_BODY_BYTES + 1);
        if (bytes.length > MAX_BODY_BYTES) throw bodyTooLarge();
        try {
            JsonNode body = JSON.readTree(bytes);
            if (body != null && body.isObject()) return body;
        } catch (IOException invalidJson) {
            throw invalidInput();
        }
        throw invalidInput();
    }

    private static String text(JsonNode body, String field) {
        JsonNode value = body.get(field);
        if (value == null || value.isNull()) return null;
        if (!value.isTextual()) throw invalidInput();
        return value.textValue();
    }

    private static IllegalArgumentException invalidInput() {
        return new IllegalArgumentException("요청한 값의 형식이 올바르지 않습니다.");
    }

    private static ResponseStatusException bodyTooLarge() {
        return new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE, "체험 요청의 크기가 너무 커요.");
    }
}
