package com.kiri.server.global.ai.factory;

import com.kiri.server.domain.mission.dto.AnswerMatchDTO;
import com.kiri.server.domain.mission.enums.Category;
import com.kiri.server.domain.question.enums.TasteType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class PromptFactory {

    private static final int MISSION_SUMMARY_SOURCE_LIMIT = 2000;

    // 답변-미션 판단 프롬프트에 넣는 글자 수 (넘으면 줄임)
    private static final int MATCH_QUESTION_LIMIT = 100;
    private static final int MATCH_ANSWER_LIMIT = 150;
    private static final int MATCH_TITLE_LIMIT = 100;
    private static final int MATCH_SUMMARY_LIMIT = 100;

    private PromptFactory() {}

    public static String answerMissionMatch(List<AnswerMatchDTO.MissionCandidate> missions, List<AnswerMatchDTO.AnswerCandidate> answers) {
        return """
                가족 나들이 앱에서 이번 주 가족 미션을 고르려고 합니다.
                가족 구성원이 '오늘의 질문'에 남긴 답변과 이번 주 후보 미션을 보고,
                답변 내용과 직접 이어지는 미션 하나와 그 답변 하나를 골라주세요.

                고른 결과는 앱에 "엄마가 '답변 내용'이라고 답해서 추천했어요"처럼 보여줍니다.
                가족이 이 문장을 보고 왜 이 미션인지 바로 납득할 수 있어야 합니다.

                [가족 답변]
                %s

                [후보 미션] (추천 점수가 높은 순)
                %s

                [판단 규칙]
                - 답변에 드러난 하고 싶은 것, 가고 싶은 곳, 좋아하는 것을 그 미션에서 실제로 하게 되는 경우만 골라주세요.
                - 카테고리가 같거나 '야외', '가족', '재미있는'처럼 막연한 공통점만 있으면 고르지 마세요.
                - 싫다, 힘들었다처럼 부정적으로 말한 내용과 이어지는 미션은 고르지 마세요.
                - 이어지는 쌍이 여러 개면 가장 분명하게 이어지는 쌍을 고르고, 비슷하면 후보 미션 목록에서 앞에 있는 미션을 골라주세요.
                - 분명하게 이어지는 쌍이 없으면 missionId와 answerId를 모두 null로 주세요.
                - 반드시 위 목록에 있는 미션 ID와 답변 ID만 사용해주세요.

                [응답 형식]
                반드시 아래 JSON 형식으로만 응답해주세요.
                JSON 외의 설명이나 Markdown은 포함하지 마세요.
                - 이어지는 쌍을 골랐으면: {"missionId": 고른 미션 ID 숫자, "answerId": 고른 답변 ID 숫자}
                - 이어지는 쌍이 없으면: {"missionId": null, "answerId": null}
                """.formatted(answerLines(answers), missionLines(missions));
    }

    // 같은 질문의 답변은 질문 아래에 모아서 질문을 한 번만 쓴다
    private static String answerLines(List<AnswerMatchDTO.AnswerCandidate> answers) {
        Map<Long, List<AnswerMatchDTO.AnswerCandidate>> byQuestion = new LinkedHashMap<>();
        for (AnswerMatchDTO.AnswerCandidate answer : answers) {
            byQuestion.computeIfAbsent(answer.familyQuestionId(), key -> new ArrayList<>()).add(answer);
        }

        List<String> blocks = new ArrayList<>();
        for (List<AnswerMatchDTO.AnswerCandidate> group : byQuestion.values()) {
            StringBuilder block = new StringBuilder("질문: ").append(oneLine(group.getFirst().question(), MATCH_QUESTION_LIMIT));
            for (AnswerMatchDTO.AnswerCandidate answer : group) {
                block.append("\n- 답변 ID ").append(answer.answerId()).append(": ")
                        .append(oneLine(answer.answer(), MATCH_ANSWER_LIMIT));
            }
            blocks.add(block.toString());
        }
        return String.join("\n\n", blocks);
    }

    private static String missionLines(List<AnswerMatchDTO.MissionCandidate> missions) {
        List<String> lines = new ArrayList<>();
        for (AnswerMatchDTO.MissionCandidate mission : missions) {
            lines.add("- 미션 ID " + mission.missionId()
                    + " | " + categoryLabel(mission.category())
                    + " | " + oneLine(mission.title(), MATCH_TITLE_LIMIT)
                    + " | " + oneLine(mission.summary(), MATCH_SUMMARY_LIMIT));
        }
        return String.join("\n", lines);
    }

    private static String categoryLabel(Category category) {
        if (category == null) {
            return "기타";
        }
        return switch (category) {
            case EXHIBITION -> "전시";
            case POPUP -> "팝업";
            case PERFORMANCE -> "공연";
            case FOOD_CAFE -> "맛집·카페";
            case OUTDOOR -> "야외";
            case EXPERIENCE -> "체험";
        };
    }

    // 줄바꿈이 목록 형식을 깨지 않게 한 줄로 만들고, 길면 앞부분만 쓴다
    private static String oneLine(String text, int limit) {
        String line = text == null ? "" : text.replaceAll("\\s+", " ").strip();
        if (line.codePointCount(0, line.length()) <= limit) {
            return line;
        }
        return line.substring(0, line.offsetByCodePoints(0, limit)).strip() + "…";
    }

    public static String missionSummary(String title, String description) {
        String source = description.length() > MISSION_SUMMARY_SOURCE_LIMIT
                ? description.substring(0, MISSION_SUMMARY_SOURCE_LIMIT)
                : description;
        return """
                가족 나들이 앱의 장소 소개 원문을 앱 화면에 3줄로 보여줄 소개 문구로 요약해주세요.

                [미션 제목]
                %s

                [장소 소개 원문]
                %s

                [요약 규칙]
                - 공백 포함 80자 이내, 1~2문장으로 써주세요. (90자를 넘으면 사용할 수 없습니다)
                - 원문에 있는 사실만 쓰고, 원문에 없는 정보(무료 여부, 이용 대상, 운영 여부 등)는 추가하지 마세요.
                - 운영시간, 요금, 주차, 문의, 주소, 교통 안내는 빼주세요.
                - 이 장소나 행사가 어떤 곳인지 드러나게 써주세요.
                - 원문의 말투를 그대로 따라 써주세요. (예: 원문이 '~이다'로 끝나면 요약도 '~이다'로)

                [응답 형식]
                반드시 아래 JSON 형식으로만 응답해주세요.
                설명이나 Markdown은 포함하지 마세요.
                {"summary": "요약 문구"}
                """.formatted(title, source);
    }

    // 나중에 수정 필요 (일단 초안만 작성)
    public static String preferenceClassification(TasteType tasteType, String question, String answer) {
        return switch (tasteType) {
            case CATEGORY -> category(question, answer);
            case INDOOR_OUTDOOR -> indoorOutdoor(question, answer);
            case DURATION -> duration(question, answer);
            case PRICE -> price(question, answer);
            case STEPS -> steps(question, answer);
        };
    }


    private static String category(String question, String answer) {
        return """
                사용자의 답변에서 선호하는 활동 카테고리를 분류해주세요.

                [질문]
                %s

                [사용자 답변]
                %s

                [분류 가능한 카테고리]
                - EXHIBITION: 전시회, 미술관, 박물관 등
                - POPUP: 팝업스토어, 팝업 전시 등
                - PERFORMANCE: 공연, 콘서트, 연극, 뮤지컬 등
                - FOOD_CAFE: 음식점, 카페, 맛집 탐방 등
                - OUTDOOR: 산책, 공원, 등산 등 야외 활동
                - EXPERIENCE: 공방, 체험 활동, 만들기 등

                [분류 규칙]
                - 질문의 내용과 사용자의 답변을 함께 고려해주세요.
                - 사용자가 선호한다고 명확하게 표현한 활동만 선택해주세요.
                - 답변에 단순히 언급된 활동은 선호한다고 판단하지 마세요.
                - 최대 3개까지 선택할 수 있습니다.
                - 선호를 판단할 근거가 부족하면 빈 배열을 반환해주세요.
                - 반드시 위에 정의된 카테고리만 사용해주세요.

                [응답 형식]
                반드시 아래 JSON 형식으로만 응답해주세요.
                JSON 외의 설명이나 Markdown은 포함하지 마세요.

                {
                  "categories": ["EXHIBITION", "POPUP"]
                }
                """.formatted(question, answer);
    }

    private static String indoorOutdoor(String question, String answer) {
        return """
                사용자의 답변에서 선호하는 활동 공간을 분류해주세요.

                [질문]
                %s

                [사용자 답변]
                %s

                [분류 가능한 값]
                - INDOOR: 실내 활동 선호
                - OUTDOOR: 야외 활동 선호

                [분류 규칙]
                - 질문의 내용과 사용자의 답변을 함께 고려해주세요.
                - 사용자의 명확한 공간 선호를 기준으로 판단해주세요.
                - 판단할 근거가 부족하면 null을 반환해주세요.
                - 반드시 INDOOR 또는 OUTDOOR 중 하나만 반환해주세요.

                [응답 형식]
                반드시 아래 JSON 형식으로만 응답해주세요.
                JSON 외의 설명이나 Markdown은 포함하지 마세요.

                {
                  "indoorOutdoor": "INDOOR"
                }
                """.formatted(question, answer);
    }

    private static String duration(String question, String answer) {
        return """
                사용자의 답변에서 선호하는 활동 시간을 분류해주세요.

                [질문]
                %s

                [사용자 답변]
                %s

                [분류 가능한 값]
                - WITHIN_1H: 1시간 이내
                - H1_TO_3: 1시간 초과 3시간 이하
                - HALF_DAY_PLUS: 반나절 이상

                [분류 규칙]
                - 질문의 내용과 사용자의 답변을 함께 고려해주세요.
                - 사용자가 선호하는 활동 시간을 기준으로 판단해주세요.
                - 답변에 시간에 대한 충분한 근거가 없다면 null을 반환해주세요.
                - 반드시 위에 정의된 값 중 하나만 사용해주세요.

                [응답 형식]
                반드시 아래 JSON 형식으로만 응답해주세요.
                JSON 외의 설명이나 Markdown은 포함하지 마세요.

                {
                  "durationLevel": "H1_TO_3"
                }
                """.formatted(question, answer);
    }

    private static String price(String question, String answer) {
        return """
                사용자의 답변에서 선호하는 활동 가격 수준을 분류해주세요.

                [질문]
                %s

                [사용자 답변]
                %s

                [분류 가능한 값]
                - FREE: 무료 활동 선호
                - LOW: 저렴한 비용의 활동 선호

                [분류 규칙]
                - 질문의 내용과 사용자의 답변을 함께 고려해주세요.
                - 무료 활동을 선호한다고 명확하게 표현하면 FREE로 분류해주세요.
                - 저렴한 비용의 활동을 선호한다고 표현하면 LOW로 분류해주세요.
                - 가격 선호를 판단할 충분한 근거가 없다면 null을 반환해주세요.
                - 반드시 FREE 또는 LOW만 사용해주세요.

                [응답 형식]
                반드시 아래 JSON 형식으로만 응답해주세요.
                JSON 외의 설명이나 Markdown은 포함하지 마세요.

                {
                  "priceLevel": "FREE"
                }
                """.formatted(question, answer);
    }

    private static String steps(String question, String answer) {
        return """
                사용자의 답변에서 선호하는 활동 강도를 분류해주세요.

                [질문]
                %s

                [사용자 답변]
                %s

                [분류 가능한 값]
                - LIGHT: 가벼운 활동
                - MODERATE: 적당한 활동
                - ACTIVE: 활동량이 많은 활동

                [분류 규칙]
                - 질문의 내용과 사용자의 답변을 함께 고려해주세요.
                - 사용자가 선호하는 활동량과 답변에 나타난 활동의 성격을 종합하여 판단해주세요.
                - 반드시 LIGHT, MODERATE, ACTIVE 중 하나를 선택해주세요.
                - 판단하기 어려운 경우에도 가장 적절한 하나를 선택해주세요.

                [응답 형식]
                반드시 아래 JSON 형식으로만 응답해주세요.
                JSON 외의 설명이나 Markdown은 포함하지 마세요.

                {
                  "activityLevel": "MODERATE"
                }
                """.formatted(question, answer);
    }
}
