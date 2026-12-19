package com.kiri.server.domain.mission.converter;

import com.kiri.server.domain.mission.entity.Mission;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

class MissionDescriptionSummarizerTest {

    @Test
    @DisplayName("90자 이하면 원문을 그대로 돌려준다.")
    void brief_short() {
        String text = "2026 한강 뚜벅뚜벅 축제는 잠수교를 보행교로 전환해 시민이 직접 걸으며 공연·체험·미식 등 다양한 문화·여가 프로그램을 즐기는 서울 대표 한강 축제입니다.";

        MissionDescriptionSummarizer.Brief brief = MissionDescriptionSummarizer.brief(text);

        assertThat(brief.text()).isEqualTo(text);
        assertThat(brief.truncated()).isFalse();
    }

    @Test
    @DisplayName("90자 안에 들어가는 앞 문장까지만 남기고, ※ 안내와 라벨 줄은 뺀다.")
    void brief_sentences() {
        String text = """
                경복궁은 1395년 태조 이성계가 새로운 조선왕조의 법궁으로 지은 궁궐이다. 북쪽에 있어 북궐이라 불리기도 했다.
                경복궁은 5대 궁궐 가운데 으뜸의 규모와 건축미를 자랑한다.
                ※ 매주 화요일 휴궁
                관람료 : 성인 3,000원""";

        MissionDescriptionSummarizer.Brief brief = MissionDescriptionSummarizer.brief(text);

        assertThat(brief.text()).isEqualTo("경복궁은 1395년 태조 이성계가 새로운 조선왕조의 법궁으로 지은 궁궐이다. 북쪽에 있어 북궐이라 불리기도 했다.");
        assertThat(brief.truncated()).isFalse();
    }

    @Test
    @DisplayName("첫 문장이 90자를 넘으면 어절 단위로 잘라 말줄임표를 붙이고 잘렸다고 표시한다.")
    void brief_longSentence() {
        String text = "서울 도심 한가운데 자리한 이 복합문화공간은 옛 공장 건물을 고쳐 만든 곳으로 전시와 공연, 마켓, 체험 프로그램이 "
                + "일 년 내내 이어져 가족 단위 방문객이 주말마다 찾는 대표적인 나들이 명소로 자리 잡았다";

        MissionDescriptionSummarizer.Brief brief = MissionDescriptionSummarizer.brief(text);

        assertThat(brief.text()).hasSizeLessThanOrEqualTo(MissionDescriptionSummarizer.MAX_LENGTH).endsWith("방문객이…");
        assertThat(brief.truncated()).isTrue();
    }

    @Test
    @DisplayName("첫 문장이 짧으면 다음 문장 일부까지 붙이고 잘렸다고 표시한다.")
    void brief_shortFirstSentence() {
        String text = "가족과 함께 걷기 좋은 숲길이다. 아차산 자락을 따라 이어지는 완만한 흙길로 중간중간 쉼터와 전망대가 있어 "
                + "어린아이나 어르신도 부담 없이 걸을 수 있으며 봄에는 진달래, 가을에는 단풍이 아름답다.";

        MissionDescriptionSummarizer.Brief brief = MissionDescriptionSummarizer.brief(text);

        assertThat(brief.text()).startsWith("가족과 함께 걷기 좋은 숲길이다. 아차산").endsWith("…");
        assertThat(brief.truncated()).isTrue();
    }

    @Test
    @DisplayName("마침표 없는 짧은 소제목 줄은 빼고 본문부터 보여준다.")
    void brief_skipHeading() {
        String text = """
                한강 뚜벅뚜벅 축제
                잠수교를 차 없는 보행교로 바꿔 시민 누구나 걸으며 즐기는 한강의 대표 걷기 축제다.""";

        assertThat(MissionDescriptionSummarizer.summarize(text))
                .isEqualTo("잠수교를 차 없는 보행교로 바꿔 시민 누구나 걸으며 즐기는 한강의 대표 걷기 축제다.");
    }

    @Test
    @DisplayName("날짜와 소수점의 마침표에서는 문장을 나누지 않는다.")
    void brief_keepDates() {
        String text = "2026.10.18 ~ 2026.10.19 이틀간 잠수교 일대 2.5km 구간에서 열린다. 행사 기간에는 차량이 통제된다. "
                + "가족 단위 참여 프로그램과 야간 공연이 준비되어 있으며 사전 신청 없이 누구나 참여할 수 있다.";

        assertThat(MissionDescriptionSummarizer.summarize(text))
                .isEqualTo("2026.10.18 ~ 2026.10.19 이틀간 잠수교 일대 2.5km 구간에서 열린다. 행사 기간에는 차량이 통제된다.");
    }

    @Test
    @DisplayName("문장부호 뒤에 닫는 따옴표가 와도 문장 경계로 보고, 들어가는 문장까지만 보여준다.")
    void brief_closingQuote() {
        String sentence = "“이 미술관은 다양한 현대 미술 작품을 소개하며 가족이 함께 전시와 교육 프로그램을 즐길 수 있는 공간이다.”";

        MissionDescriptionSummarizer.Brief brief = MissionDescriptionSummarizer.brief(sentence + " " + sentence);

        assertThat(brief.text()).isEqualTo(sentence);
        assertThat(brief.truncated()).isFalse();
    }

    @Test
    @DisplayName("'행사 개요'처럼 '개요'로 끝나는 소제목도 빼고 본문부터 보여준다.")
    void brief_skipOverviewHeading() {
        String text = """
                행사 개요
                잠수교를 차 없는 보행교로 바꿔 시민 누구나 걸으며 즐기는 한강의 대표 걷기 축제다.""";

        assertThat(MissionDescriptionSummarizer.summarize(text))
                .isEqualTo("잠수교를 차 없는 보행교로 바꿔 시민 누구나 걸으며 즐기는 한강의 대표 걷기 축제다.");
    }

    @Test
    @DisplayName("자르는 자리에 이모지가 걸리면 이모지 가운데서 자르지 않고 그 앞에서 자른다.")
    void brief_doesNotSplitSurrogatePair() {
        String text = "가".repeat(88) + "😀" + "가".repeat(10);

        MissionDescriptionSummarizer.Brief brief = MissionDescriptionSummarizer.brief(text);

        assertThat(brief.text()).isEqualTo("가".repeat(88) + "…");
        assertThat(brief.truncated()).isTrue();
    }

    @Test
    @DisplayName("null이나 빈 문자열은 그대로 돌려준다.")
    void brief_blank() {
        assertThat(MissionDescriptionSummarizer.summarize(null)).isNull();
        assertThat(MissionDescriptionSummarizer.summarize("  ")).isEqualTo("  ");
    }

    @Test
    @DisplayName("저장된 AI 요약이 있으면 요약을, 없으면 자른 설명을 보여준다.")
    void display() {
        String longText = "국립현대미술관 서울관은 경복궁과 북촌 사이 옛 국군기무사령부 터에 자리한 미술관으로 회화·설치·영상·디자인 등 "
                + "다양한 장르의 동시대 미술을 소개하는 기획 전시와 함께 어린이 대상 교육 프로그램도 꾸준히 운영하고 있다.";
        Mission summarized = Mission.builder().description(longText).build();
        ReflectionTestUtils.setField(summarized, "descriptionSummary", "경복궁 옆에서 동시대 미술 전시와 어린이 교육 프로그램을 만날 수 있는 미술관이다.");
        Mission pending = Mission.builder().description(longText).build();

        assertThat(MissionDescriptionSummarizer.display(summarized))
                .isEqualTo("경복궁 옆에서 동시대 미술 전시와 어린이 교육 프로그램을 만날 수 있는 미술관이다.");
        assertThat(MissionDescriptionSummarizer.display(pending)).endsWith("…");
    }
}
