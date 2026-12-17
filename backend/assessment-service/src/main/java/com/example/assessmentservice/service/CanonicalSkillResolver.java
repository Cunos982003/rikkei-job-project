package com.example.assessmentservice.service;

import com.example.assessmentservice.entity.Skill;
import com.example.assessmentservice.repository.SkillRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.*;

@Component
@RequiredArgsConstructor
public class CanonicalSkillResolver {

    private static final Map<String, String> ALIAS_MAP = Map.ofEntries(
            Map.entry("JAVA", "JAVA_CORE"),
            Map.entry("JAVACORE", "JAVA_CORE"),
            Map.entry("SPRING", "SPRING_BOOT"),
            Map.entry("SPRINGBOOT", "SPRING_BOOT"),
            Map.entry("REACTJS", "REACT"),
            Map.entry("REACT.JS", "REACT"),
            Map.entry("TS", "TYPESCRIPT"),
            Map.entry("JS", "JAVASCRIPT"),
            Map.entry("POSTGRESQL", "SQL"),
            Map.entry("MYSQL", "SQL"),
            Map.entry("RESTFUL API", "REST_API"),
            Map.entry("REST API", "REST_API"),
            Map.entry("TAILWIND", "TAILWIND_CSS")
    );

    private final SkillRepository skillRepository;

    public Optional<Skill> resolve(String rawSkillId, String rawSkillCode, String rawSkillName) {
        List<Skill> allSkills = skillRepository.findAll();
        return resolveFromCatalog(allSkills, rawSkillId, rawSkillCode, rawSkillName);
    }

    public Optional<Skill> resolveFromCatalog(
            List<Skill> catalog,
            String rawSkillId,
            String rawSkillCode,
            String rawSkillName) {
        if (catalog == null || catalog.isEmpty()) {
            return Optional.empty();
        }
        Map<UUID, Skill> byId = new HashMap<>();
        Map<String, Skill> byCode = new HashMap<>();
        Map<String, Skill> byName = new HashMap<>();
        for (Skill s : catalog) {
            if (s.getId() != null) byId.put(s.getId(), s);
            if (StringUtils.hasText(s.getCode())) byCode.put(normalizeKey(s.getCode()), s);
            if (StringUtils.hasText(s.getName())) byName.put(s.getName().trim().toLowerCase(Locale.ROOT), s);
        }

        // 1. Direct UUID match
        if (StringUtils.hasText(rawSkillId)) {
            try {
                UUID parsed = UUID.fromString(rawSkillId.trim());
                if (byId.containsKey(parsed)) {
                    return Optional.of(byId.get(parsed));
                }
            } catch (IllegalArgumentException ignored) {
            }
        }

        // 2. Code match (skillCode -> skillId -> alias)
        for (String candidate : List.of(
                rawSkillCode != null ? rawSkillCode : "",
                rawSkillId != null ? rawSkillId : "",
                rawSkillName != null ? rawSkillName : "")) {
            if (!StringUtils.hasText(candidate)) continue;
            String key = normalizeKey(candidate);
            if (byCode.containsKey(key)) {
                return Optional.of(byCode.get(key));
            }
            String alias = ALIAS_MAP.get(key);
            if (alias != null && byCode.containsKey(alias)) {
                return Optional.of(byCode.get(alias));
            }
            String aliasUpper = ALIAS_MAP.get(candidate.trim().toUpperCase(Locale.ROOT));
            if (aliasUpper != null && byCode.containsKey(aliasUpper)) {
                return Optional.of(byCode.get(aliasUpper));
            }
        }

        // 3. Case-insensitive name match
        if (StringUtils.hasText(rawSkillName)) {
            Skill byExactName = byName.get(rawSkillName.trim().toLowerCase(Locale.ROOT));
            if (byExactName != null) {
                return Optional.of(byExactName);
            }
        }
        return Optional.empty();
    }

    private static String normalizeKey(String value) {
        return value.trim()
                .toUpperCase(Locale.ROOT)
                .replaceAll("[\\s\\-/]+", "_");
    }
}
