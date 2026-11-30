package com.example.jobservice.candidatesearch.client;
import com.example.jobservice.candidatesearch.dto.PublicCandidate;
import java.util.*;
public interface PublicCandidateClient { List<PublicCandidate> search(List<String> skillCodes,int page,int size); }

