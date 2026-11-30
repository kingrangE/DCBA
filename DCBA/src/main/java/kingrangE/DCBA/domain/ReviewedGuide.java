package kingrangE.DCBA.domain;

import jakarta.persistence.*;
import lombok.Getter;

@Entity
@Getter
public class ReviewedGuide {
    @Id
    private Long exerciseId;
    @OneToOne(fetch = FetchType.LAZY)
    @MapsId
    @JoinColumn(name = "exercise_id")
    private Exercise exercise;
    @Column(nullable = false, unique = true, length = 128)
    private String scenarioKey;
    @Column(nullable = false, length = 360)
    private String mechanism;
    @Column(nullable = false, length = 220)
    private String title;
    @Column(nullable = false, columnDefinition = "TEXT")
    private String summary;
    @Column(nullable = false, columnDefinition = "TEXT")
    private String body;
}
