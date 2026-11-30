package com.example.profileservice.skill.api;

import com.example.profileservice.common.ApiResponse;
import com.example.profileservice.common.domain.Visibility;
import com.example.profileservice.entity.*;
import com.example.profileservice.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.core.*; import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@RequestMapping("/api/v1/profiles/internal")
@RequiredArgsConstructor
public class InternalCandidateSearchController {
 private final CandidateProfileRepository profiles; private final SkillRepository skills; private final SkillScoreRepository scores;
 @GetMapping("/public-candidates") public ResponseEntity<ApiResponse<Map<String,Object>>> search(@RequestParam(required=false)String skillCodes,@RequestParam(defaultValue="0")int page,@RequestParam(defaultValue="50")int size,@RequestHeader(value="Authorization",required=false)String auth){
  Authentication a=SecurityContextHolder.getContext().getAuthentication(); if((a==null||!a.isAuthenticated()||"anonymousUser".equals(a.getPrincipal()))&&(auth==null||!auth.startsWith("Bearer ")))return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ApiResponse.error(HttpStatus.UNAUTHORIZED,"Yêu cầu đăng nhập"));
  Set<String> wanted=new HashSet<>();if(skillCodes!=null&&!skillCodes.isBlank())for(String s:skillCodes.split(","))wanted.add(s.trim().toUpperCase());
  Map<UUID,Skill> byId=new HashMap<>();for(Skill s:skills.findAll())byId.put(s.getId(),s);
  List<CandidateProfile> all=profiles.findAll().stream().filter(p->p.getVisibility()==Visibility.PUBLIC).filter(p->{if(wanted.isEmpty())return true;Set<String> codes=new HashSet<>();for(SkillScore sc:scores.findByUserId(p.getUserId()))if(sc.getVerifiedScore()!=null){Skill sk=byId.get(sc.getSkillId());if(sk!=null&&sk.getCode()!=null)codes.add(sk.getCode().toUpperCase());}for(String w:wanted)if(!codes.contains(w))return false;return true;}).sorted(Comparator.comparing(CandidateProfile::getCreatedAt,Comparator.nullsLast(Comparator.reverseOrder()))).toList();
  int safePage=Math.max(page,0),safeSize=Math.min(Math.max(size,1),500),total=all.size(),from=Math.min(safePage*safeSize,total),to=Math.min(from+safeSize,total);List<Map<String,Object>> items=new ArrayList<>();
  for(CandidateProfile p:all.subList(from,to)){List<Map<String,Object>> skillItems=new ArrayList<>();for(SkillScore sc:scores.findByUserId(p.getUserId()))if(sc.getVerifiedScore()!=null){Skill sk=byId.get(sc.getSkillId());if(sk!=null){Map<String,Object> x=new LinkedHashMap<>();x.put("id",sk.getId().toString());x.put("code",sk.getCode());x.put("name",sk.getName());x.put("verifiedScore",sc.getVerifiedScore().intValue());skillItems.add(x);}}
   Map<String,Object> item=new LinkedHashMap<>();item.put("userId",p.getUserId());item.put("fullName",p.getFullName());item.put("avatarUrl",p.getAvatarUrl());item.put("title",p.getHeadline()!=null?p.getHeadline():p.getProgram());item.put("program",p.getProgram());item.put("skills",skillItems);items.add(item);
  }
  Map<String,Object> data=new LinkedHashMap<>();data.put("items",items);data.put("page",safePage);data.put("size",safeSize);data.put("totalElements",total);return ResponseEntity.ok(ApiResponse.success("Lấy danh sách ứng viên PUBLIC thành công",data));
 }
}

