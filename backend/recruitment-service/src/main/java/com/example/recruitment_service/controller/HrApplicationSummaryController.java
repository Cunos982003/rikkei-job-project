package com.example.recruitment_service.controller;

import com.example.recruitment_service.dto.ApiResponse;
import com.example.recruitment_service.integration.JobServiceClient;
import com.example.recruitment_service.security.UserPrincipal;
import jakarta.persistence.EntityManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.util.*;

import io.swagger.v3.oas.annotations.Operation;
@RestController
@RequestMapping("/api/v1/hr/applications")
public class HrApplicationSummaryController {
 private final EntityManager entityManager;
 private JobServiceClient jobServiceClient;

 public HrApplicationSummaryController(EntityManager entityManager) {
  this.entityManager = entityManager;
 }

 @Autowired(required = false)
 public void setJobServiceClient(JobServiceClient jobServiceClient) {
  this.jobServiceClient = jobServiceClient;
 }

 public record Summary(UUID jobId,long submitted,long screening,long interview,long offer,long hired,long rejected){}
 @Operation(summary = "Lấy thông tin has vai trò")
 @GetMapping("/summary")
 @PreAuthorize("hasRole('HR')")
 public ResponseEntity<ApiResponse<List<Summary>>> summary(@AuthenticationPrincipal UserPrincipal hr){
  if(hr.companyId()==null)return ResponseEntity.ok(ApiResponse.success("Lấy thống kê đơn ứng tuyển thành công",List.of()));
  Set<UUID> excludedJobIds = jobServiceClient != null
          ? jobServiceClient.findRestrictedPrivateJobIdsForHr(hr.companyId(), hr.id())
          : Set.of();
  List<Object[]> rows=entityManager.createQuery("select r.job_id, r.status, count(r) from Recruitment r where r.company_id = :companyId group by r.job_id, r.status",Object[].class).setParameter("companyId",hr.companyId()).getResultList();
  Map<UUID,SummaryBuilder> map=new LinkedHashMap<>();for(Object[] row:rows){UUID job=(UUID)row[0];if(excludedJobIds.contains(job))continue;String status=row[1]==null?null:row[1].toString();long count=((Number)row[2]).longValue();map.computeIfAbsent(job,k->new SummaryBuilder(k)).add(status,count);}List<Summary> out=new ArrayList<>();for(SummaryBuilder b:map.values())out.add(b.build());return ResponseEntity.ok(ApiResponse.success("Lấy thống kê đơn ứng tuyển thành công",out));
 }
 private static class SummaryBuilder{final UUID jobId;long submitted,screening,interview,offer,hired,rejected;SummaryBuilder(UUID j){jobId=j;}void add(String s,long n){if(s==null)return;switch(s){case"SUBMITTED"->submitted=n;case"SCREENING"->screening=n;case"INTERVIEW"->interview=n;case"OFFER"->offer=n;case"HIRED"->hired=n;case"REJECTED"->rejected=n;}}Summary build(){return new Summary(jobId,submitted,screening,interview,offer,hired,rejected);}}
}
