package com.kiri.server.domain.mission.repository;

import com.kiri.server.domain.mission.entity.Mission;
import com.kiri.server.domain.mission.enums.DescriptionSummaryStatus;
import com.kiri.server.domain.mission.enums.MissionStatus;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface MissionRepository extends JpaRepository<Mission, Long> {

    @Query("SELECT m FROM Mission m JOIN FETCH m.place WHERE m.title = :title")
    List<Mission> findAllWithPlaceByTitle(@Param("title") String title);

    @Query("SELECT m FROM Mission m JOIN FETCH m.place WHERE m.id = :id")
    Optional<Mission> findWithPlaceById(@Param("id") Long id);

    @Query("SELECT m FROM Mission m JOIN FETCH m.place WHERE m.id IN :ids")
    List<Mission> findAllWithPlaceByIdIn(@Param("ids") List<Long> ids);

    @Query(value = """
            SELECT m.mission_id
              FROM mission m
              JOIN place p ON p.place_id = m.place_id
             WHERE m.status = 'ACTIVE'
               AND (m.mission_type = 'PERMANENT'
                    OR ((m.start_date IS NULL OR m.start_date <= :date)
                        AND (m.end_date IS NULL OR m.end_date >= :date)))
               AND p.place_id <> :excludePlaceId
               AND p.latitude BETWEEN :minLatitude AND :maxLatitude
               AND p.longitude BETWEEN :minLongitude AND :maxLongitude
               AND 2 * 6371 * asin(sqrt(
                       power(sin(radians(p.latitude - :latitude) / 2), 2)
                       + cos(radians(:latitude)) * cos(radians(p.latitude))
                       * power(sin(radians(p.longitude - :longitude) / 2), 2))) <= :distanceKm
            """, nativeQuery = true)
    List<Long> findNearbyIds(@Param("latitude") double latitude,
                             @Param("longitude") double longitude,
                             @Param("minLatitude") double minLatitude,
                             @Param("maxLatitude") double maxLatitude,
                             @Param("minLongitude") double minLongitude,
                             @Param("maxLongitude") double maxLongitude,
                             @Param("distanceKm") double distanceKm,
                             @Param("excludePlaceId") Long excludePlaceId,
                             @Param("date") LocalDate date);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE Mission m
               SET m.status = com.kiri.server.domain.mission.enums.MissionStatus.ENDED,
                   m.updatedAt = :now
             WHERE m.status = com.kiri.server.domain.mission.enums.MissionStatus.ACTIVE
               AND m.missionType = com.kiri.server.domain.mission.enums.MissionType.PERIOD
               AND m.endDate < :today
            """)
    int endExpired(@Param("today") LocalDate today, @Param("now") LocalDateTime now);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE Mission m
               SET m.status = com.kiri.server.domain.mission.enums.MissionStatus.ACTIVE,
                   m.updatedAt = :now
             WHERE m.status = com.kiri.server.domain.mission.enums.MissionStatus.CHECK_REQUIRED
               AND (m.missionType = com.kiri.server.domain.mission.enums.MissionType.PERMANENT OR m.endDate >= :today)
               AND EXISTS (SELECT r.id FROM ExternalRecord r
                            WHERE r.mission = m
                              AND r.processStatus = com.kiri.server.domain.external.enums.ProcessStatus.PROCESSED)
            """)
    int publishPending(@Param("today") LocalDate today, @Param("now") LocalDateTime now);

    @Query("""
    SELECT m
    FROM Mission m
    JOIN FETCH m.place
    WHERE m.status = com.kiri.server.domain.mission.enums.MissionStatus.ACTIVE
      AND (
          m.missionType <> com.kiri.server.domain.mission.enums.MissionType.PERIOD
          OR m.endDate IS NULL
          OR m.endDate >= :today
      )
    """)
    List<Mission> findAllRecommendableMissions(@Param("today") LocalDate today);

    @Query("""
        SELECT m.id
        FROM Mission m
        WHERE m.status = com.kiri.server.domain.mission.enums.MissionStatus.ACTIVE
          AND m.missionType = com.kiri.server.domain.mission.enums.MissionType.PERIOD
          AND m.endDate < :today
        """)
    List<Long> findExpiredMissionIds(@Param("today") LocalDate today);

    List<Mission> findBySummaryStatusAndStatusInOrderByIdAsc(DescriptionSummaryStatus summaryStatus, Collection<MissionStatus> statuses, Limit limit);

    // 요약 컬럼만 바꾼다. 요약하는 사이 원문이 바뀌었거나 이미 처리됐으면 0을 돌려준다
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE Mission m
               SET m.descriptionSummary = :summary,
                   m.summaryStatus = :next
             WHERE m.id = :id
               AND m.summaryStatus = com.kiri.server.domain.mission.enums.DescriptionSummaryStatus.PENDING
               AND m.description = :description
            """)
    int updateSummaryIfUnchanged(@Param("id") Long id,
                                 @Param("description") String description,
                                 @Param("summary") String summary,
                                 @Param("next") DescriptionSummaryStatus next);

    // 실패 횟수를 올리고, 정해진 횟수에 닿으면 FAILED로 바꾼다. 원문이 바뀌었으면 0을 돌려준다
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE Mission m
               SET m.summaryAttempts = m.summaryAttempts + 1,
                   m.summaryStatus = CASE WHEN m.summaryAttempts + 1 >= :maxAttempts
                                          THEN com.kiri.server.domain.mission.enums.DescriptionSummaryStatus.FAILED
                                          ELSE com.kiri.server.domain.mission.enums.DescriptionSummaryStatus.PENDING END
             WHERE m.id = :id
               AND m.summaryStatus = com.kiri.server.domain.mission.enums.DescriptionSummaryStatus.PENDING
               AND m.description = :description
            """)
    int failSummaryIfUnchanged(@Param("id") Long id,
                               @Param("description") String description,
                               @Param("maxAttempts") int maxAttempts);
}
