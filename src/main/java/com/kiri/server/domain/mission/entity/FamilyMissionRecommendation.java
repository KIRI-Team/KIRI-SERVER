package com.kiri.server.domain.mission.entity;

import com.kiri.server.domain.family.entity.Family;
import com.kiri.server.domain.question.entity.MemberAnswer;
import com.kiri.server.global.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "family_mission_recommendation",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_family_mission_recommendation_period", columnNames = {"family_id", "started_at"})
        }
)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Builder
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class FamilyMissionRecommendation extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "family_mission_recommendation_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "family_id", nullable = false)
    private Family family;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "mission_id", nullable = false)
    private Mission mission;

    @Column(name = "recommendation_score", nullable = false)
    private BigDecimal recommendationScore;

    @Column(name = "recommendation_rank", nullable = false)
    private Integer recommendationRank;

    @Column(name = "started_at", nullable = false)
    private LocalDateTime startedAt;

    @Column(name = "ended_at", nullable = false)
    private LocalDateTime endedAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "basis_member_answer_id")
    private MemberAnswer basisAnswer;

    public void markCompleted(LocalDateTime completedAt) {
        this.completedAt = completedAt;
    }

    public void recordBasis(MemberAnswer basisAnswer) {
        this.basisAnswer = basisAnswer;
    }

    public void replaceMission(Mission mission, BigDecimal recommendationScore) {
        this.mission = mission;
        this.recommendationScore = recommendationScore;
        this.basisAnswer = null;
    }
}
