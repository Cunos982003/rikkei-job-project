package com.example.jobservice.match.service;

import com.example.jobservice.match.dto.MatchSkillItem;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Helper dùng chung để tuần tự hóa / giải tuần tự hóa trường JSON detail trong bảng match_scores.
 */
public final class MatchDetailCodec {

    public record ParsedDetail(List<MatchSkillItem> met, List<MatchSkillItem> missing) {}

    private MatchDetailCodec() {
    }

    public static String serialize(ObjectMapper mapper, MatchCalculator.MatchResult matchResult) {
        try {
            Map<String, Object> detailMap = new LinkedHashMap<>();
            detailMap.put("met", matchResult.met());
            detailMap.put("missing", matchResult.missing());
            return mapper.writeValueAsString(detailMap);
        } catch (Exception e) {
            return "{}";
        }
    }

    public static ParsedDetail parse(ObjectMapper mapper, String detailJson) {
        if (detailJson == null || detailJson.isBlank() || "{}".equals(detailJson)) {
            return new ParsedDetail(List.of(), List.of());
        }
        try {
            JsonNode node = mapper.readTree(detailJson);
            return new ParsedDetail(parseList(node.get("met")), parseList(node.get("missing")));
        } catch (Exception e) {
            return new ParsedDetail(List.of(), List.of());
        }
    }

    private static List<MatchSkillItem> parseList(JsonNode arrayNode) {
        if (arrayNode == null || !arrayNode.isArray()) {
            return List.of();
        }
        List<MatchSkillItem> items = new ArrayList<>(arrayNode.size());
        for (JsonNode item : arrayNode) {
            String skill = item.hasNonNull("skill")
                    ? item.get("skill").asText()
                    : (item.hasNonNull("skillName") ? item.get("skillName").asText() : "");
            String skillCode = item.hasNonNull("skillCode") ? item.get("skillCode").asText() : "";
            boolean required = item.hasNonNull("required") && item.get("required").asBoolean();
            int minScore = item.hasNonNull("minScore") ? item.get("minScore").asInt() : 0;
            int candidateScore = item.hasNonNull("candidateScore") ? item.get("candidateScore").asInt() : 0;
            int gap = item.hasNonNull("gap") ? item.get("gap").asInt() : 0;
            items.add(new MatchSkillItem(skill, skillCode, required, minScore, candidateScore, gap));
        }
        return items;
    }
}
