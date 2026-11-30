package com.example.jobservice.candidatesearch.client;

import com.example.jobservice.candidatesearch.dto.PublicCandidate;
import com.example.jobservice.match.client.CandidateSkillScore;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
@ConditionalOnProperty(name="candidate.skills.stub", havingValue="true", matchIfMissing=false)
public class StubPublicCandidateClient implements PublicCandidateClient {
    private final Map<UUID, PublicCandidate> candidates = new LinkedHashMap<>();

    public void setCandidates(List<PublicCandidate> values) {
        candidates.clear();
        for (PublicCandidate value : values) candidates.put(value.userId(), value);
    }

    public void clear() { candidates.clear(); }

    @Override
    public List<PublicCandidate> search(List<String> skillCodes, int page, int size) {
        Set<String> wanted = new HashSet<>();
        if (skillCodes != null) for (String code : skillCodes) if (code != null) wanted.add(code.trim().toUpperCase());
        List<PublicCandidate> result = candidates.values().stream().filter(c -> {
            if (wanted.isEmpty()) return true;
            Set<String> codes = new HashSet<>();
            for (CandidateSkillScore s : c.skills()) if (s.skillCode() != null) codes.add(s.skillCode().trim().toUpperCase());
            for (String code : wanted) if (!codes.contains(code)) return false;
            return true;
        }).toList();
        int from = Math.min(Math.max(page, 0) * Math.max(size, 1), result.size());
        int to = Math.min(from + Math.max(size, 1), result.size());
        return new ArrayList<>(result.subList(from, to));
    }
}

