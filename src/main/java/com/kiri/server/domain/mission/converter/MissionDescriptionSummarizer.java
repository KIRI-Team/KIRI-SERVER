package com.kiri.server.domain.mission.converter;

import com.kiri.server.domain.mission.entity.Mission;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

public final class MissionDescriptionSummarizer {

    public static final int MAX_LENGTH = 90;
    private static final int MIN_LENGTH = 40;
    private static final int HEADING_MAX_LENGTH = 25;
    private static final String ELLIPSIS = "…";
    private static final String TRAILING_JOINERS = ",·/(-~";

    // 문장부호 뒤에 닫는 따옴표·괄호가 와도('…공간이다.” ') 문장 경계로 본다. '2026. 10.' 같은 날짜는 앞이 숫자라 나누지 않는다
    private static final Pattern SENTENCE_END = Pattern.compile("(?<=[가-힣A-Za-z)\\]'\"”’][.!?。]['\"”’)\\]]?)\\s+");
    // '~다', '~요'로 끝나면 문장으로 본다. 단 '행사 개요'처럼 '개요'로 끝나는 소제목은 문장이 아니다
    private static final Pattern TERMINAL = Pattern.compile("[.!?。]['\"”’)\\]]?$|다$|(?<!개)요$");
    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final Pattern NOTE_LINE = Pattern.compile(
            "^(?:[※*■□▶▷◆◇○●•\\-]|(?:기간|일시|일정|날짜|시간|장소|위치|대상|요금|참가비|비용|입장료|관람료|문의|주최|주관|후원"
                    + "|신청|접수|운영|정원|인원|준비물|주소|교통|주차|휴무|휴관|홈페이지)\\s*[:：])");

    private MissionDescriptionSummarizer() {
    }

    public record Brief(String text, boolean truncated) {
    }

    public static String display(Mission mission) {
        if (mission.getDescriptionSummary() != null) {
            return mission.getDescriptionSummary();
        }
        return summarize(mission.getDescription());
    }

    public static String summarize(String description) {
        return brief(description).text();
    }

    public static Brief brief(String description) {
        if (description == null || description.isBlank()) {
            return new Brief(description, false);
        }
        List<String> sentences = sentences(description);
        if (sentences.isEmpty()) {
            return cut(SPACES.matcher(description).replaceAll(" ").trim(), MAX_LENGTH);
        }

        StringBuilder summary = new StringBuilder();
        for (String sentence : sentences) {
            if (summary.isEmpty()) {
                if (sentence.length() > MAX_LENGTH) {
                    return cut(sentence, MAX_LENGTH);
                }
                summary.append(sentence);
                continue;
            }
            int remaining = MAX_LENGTH - summary.length() - 1;
            if (sentence.length() <= remaining) {
                summary.append(' ').append(sentence);
                continue;
            }
            if (summary.length() < MIN_LENGTH) {
                Brief rest = cut(sentence, remaining);
                return new Brief(summary + " " + rest.text(), rest.truncated());
            }
            break;
        }
        return new Brief(summary.toString(), false);
    }

    private static List<String> sentences(String description) {
        List<String> lines = new ArrayList<>();
        for (String line : description.split("\\r?\\n")) {
            String trimmed = SPACES.matcher(line).replaceAll(" ").trim();
            if (!trimmed.isEmpty() && !NOTE_LINE.matcher(trimmed).find()) {
                lines.add(trimmed);
            }
        }

        List<String> sentences = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (i < lines.size() - 1 && isHeading(line)) {
                continue;
            }
            for (String sentence : SENTENCE_END.split(line)) {
                if (!sentence.isBlank()) {
                    sentences.add(sentence.trim());
                }
            }
        }
        return sentences;
    }

    private static boolean isHeading(String line) {
        return line.length() <= HEADING_MAX_LENGTH && !TERMINAL.matcher(line).find();
    }

    private static Brief cut(String text, int limit) {
        if (text.length() <= limit) {
            return new Brief(text, false);
        }
        int end = limit - ELLIPSIS.length();
        // 이모지 같은 서로게이트 쌍 가운데서 자르지 않는다
        if (Character.isHighSurrogate(text.charAt(end - 1))) {
            end--;
        }
        String head = text.substring(0, end);
        int lastSpace = head.lastIndexOf(' ');
        if (lastSpace >= head.length() / 2) {
            head = head.substring(0, lastSpace);
        }
        head = head.strip();
        while (!head.isEmpty() && TRAILING_JOINERS.indexOf(head.charAt(head.length() - 1)) >= 0) {
            head = head.substring(0, head.length() - 1).strip();
        }
        return new Brief(head + ELLIPSIS, true);
    }
}
