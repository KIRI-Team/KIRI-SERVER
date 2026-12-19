package com.kiri.server.domain.mission.repository;

import com.kiri.server.domain.mission.entity.Mission;
import com.kiri.server.domain.mission.enums.Category;
import com.kiri.server.domain.mission.enums.DescriptionSummaryStatus;
import com.kiri.server.domain.mission.enums.MissionType;
import com.kiri.server.domain.place.entity.Place;
import com.kiri.server.domain.place.enums.PlaceType;
import com.kiri.server.domain.place.repository.PlaceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
class MissionSummaryRepositoryTest {

    private static final String DESCRIPTION = "원문 설명";

    @Autowired
    private MissionRepository missionRepository;

    @Autowired
    private PlaceRepository placeRepository;

    private Long missionId;

    @BeforeEach
    void setUp() {
        Place place = placeRepository.save(Place.builder()
                .name("국립현대미술관 서울")
                .placeType(PlaceType.TOURIST_SPOT)
                .regionCode("11110")
                .latitude(new BigDecimal("37.5786000"))
                .longitude(new BigDecimal("126.9800000"))
                .build());
        missionId = missionRepository.save(Mission.builder()
                .place(place)
                .title("국립현대미술관 관람하기")
                .description(DESCRIPTION)
                .category(Category.EXHIBITION)
                .missionType(MissionType.PERMANENT)
                .build()).getId();
    }

    @Test
    @DisplayName("원문이 그대로면 요약 컬럼만 바꾼다.")
    void updateSummaryIfUnchanged() {
        int updated = missionRepository.updateSummaryIfUnchanged(
                missionId, DESCRIPTION, "요약", DescriptionSummaryStatus.SUMMARIZED);

        Mission mission = missionRepository.findById(missionId).orElseThrow();
        assertThat(updated).isEqualTo(1);
        assertThat(mission.getDescriptionSummary()).isEqualTo("요약");
        assertThat(mission.getSummaryStatus()).isEqualTo(DescriptionSummaryStatus.SUMMARIZED);
        assertThat(mission.getDescription()).isEqualTo(DESCRIPTION);
    }

    @Test
    @DisplayName("요약하는 사이 원문이 바뀌었으면 저장하지 않는다.")
    void updateSummaryIfUnchanged_descriptionChanged() {
        int updated = missionRepository.updateSummaryIfUnchanged(
                missionId, "예전 원문", "요약", DescriptionSummaryStatus.SUMMARIZED);

        Mission mission = missionRepository.findById(missionId).orElseThrow();
        assertThat(updated).isZero();
        assertThat(mission.getDescriptionSummary()).isNull();
        assertThat(mission.getSummaryStatus()).isEqualTo(DescriptionSummaryStatus.PENDING);
    }

    @Test
    @DisplayName("실패 횟수를 올리고, 정해진 횟수에 닿으면 FAILED로 바꾼다.")
    void failSummaryIfUnchanged() {
        missionRepository.failSummaryIfUnchanged(missionId, DESCRIPTION, 2);
        Mission afterFirst = missionRepository.findById(missionId).orElseThrow();
        assertThat(afterFirst.getSummaryAttempts()).isEqualTo(1);
        assertThat(afterFirst.getSummaryStatus()).isEqualTo(DescriptionSummaryStatus.PENDING);

        missionRepository.failSummaryIfUnchanged(missionId, DESCRIPTION, 2);
        Mission afterSecond = missionRepository.findById(missionId).orElseThrow();
        assertThat(afterSecond.getSummaryAttempts()).isEqualTo(2);
        assertThat(afterSecond.getSummaryStatus()).isEqualTo(DescriptionSummaryStatus.FAILED);
    }
}
