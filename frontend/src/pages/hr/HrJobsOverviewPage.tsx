import { useMemo, useState } from "react";
import { useNavigate } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import { AlertCircle, RefreshCw, Search, Briefcase } from "lucide-react";
import { jobCandidatesApi, type ApplicationJobSummary, type JobSummaryItem } from "../../api/endpoints/jobCandidates.api";
import { jobCandidateKeys } from "../../api/queryKeys";
import { JobStatusBadge } from "../../components/hr/JobStatusBadge";
import { Button } from "../../components/common/Button";
import { Card, CardContent } from "../../components/common/Card";
import type { JobStatus } from "../../api/endpoints/hrJobs.api";

const STATUS_OPTIONS: { value: string; label: string }[] = [
  { value: "ALL", label: "Tất cả" },
  { value: "DRAFT", label: "Nháp" },
  { value: "PENDING", label: "Chờ duyệt" },
  { value: "APPROVED", label: "Đã duyệt" },
  { value: "REJECTED", label: "Bị trả lại" },
  { value: "CLOSED", label: "Đã đóng" },
  { value: "EXPIRED", label: "Hết hạn" },
];

export function HrJobsOverviewPage() {
  const navigate = useNavigate();
  const [status, setStatus] = useState("ALL");

  const jobsQuery = useQuery({
    queryKey: jobCandidateKeys.overview(),
    queryFn: async () => (await jobCandidatesApi.getJobSummaries()).data,
  });

  const applicationsQuery = useQuery({
    queryKey: jobCandidateKeys.applicationSummary(),
    queryFn: async () => (await jobCandidatesApi.getApplicationSummaries()).data,
    retry: false,
  });

  const applicationByJob = useMemo(() => {
    const map = new Map<string, ApplicationJobSummary>();
    for (const item of applicationsQuery.data ?? []) map.set(item.jobId, item);
    return map;
  }, [applicationsQuery.data]);

  const jobs = (jobsQuery.data ?? []).filter((job: JobSummaryItem) => status === "ALL" || job.status === status);

  if (jobsQuery.isLoading) {
    return <Card><CardContent className="py-12 text-center text-sm text-muted">Đang tải tổng quan tin tuyển dụng...</CardContent></Card>;
  }

  if (jobsQuery.isError) {
    return <div className="rounded-xl border border-rose-200 bg-rose-50 p-4 text-sm text-danger flex items-center justify-between"><div className="flex items-center gap-2"><AlertCircle className="h-5 w-5" />Không thể tải tổng quan tin tuyển dụng.</div><Button size="sm" variant="outline" leftIcon={<RefreshCw className="h-3.5 w-3.5" />} onClick={() => jobsQuery.refetch()}>Thử lại</Button></div>;
  }

  return (
    <div className="mx-auto max-w-7xl space-y-6">
      <div className="border-b border-border pb-4"><h1 className="text-2xl font-bold text-foreground">Tổng quan tin tuyển dụng</h1><p className="mt-1 text-sm text-muted">Theo dõi đơn ứng tuyển, danh sách quan tâm và lời mời theo từng JD.</p></div>

      <div className="flex items-center gap-2 overflow-x-auto"><span className="text-xs font-semibold text-muted">Trạng thái:</span>{STATUS_OPTIONS.map(option => <button key={option.value} type="button" onClick={() => setStatus(option.value)} className={status === option.value ? "rounded-lg border border-primary bg-primary px-3 py-1.5 text-xs font-semibold text-white" : "rounded-lg border border-border bg-surface px-3 py-1.5 text-xs font-semibold text-muted hover:text-foreground"}>{option.label}</button>)}</div>

      {applicationsQuery.isError && <div className="rounded-lg border border-amber-200 bg-amber-50 px-4 py-3 text-xs text-amber-800">Không thể tải số đơn theo trạng thái lúc này. Giá trị này sẽ hiển thị là “—”.</div>}

      {jobs.length === 0 ? (
        <Card><CardContent className="py-16 text-center"><Briefcase className="mx-auto h-10 w-10 text-muted" /><h3 className="mt-3 text-base font-semibold text-foreground">Không có tin tuyển dụng phù hợp</h3><p className="mt-1 text-sm text-muted">Hãy thay đổi bộ lọc trạng thái hoặc tạo tin tuyển dụng mới.</p></CardContent></Card>
      ) : (
        <Card><div className="overflow-x-auto"><table className="w-full text-left text-sm"><thead className="border-b border-border bg-slate-50 text-xs font-semibold uppercase text-muted"><tr><th className="px-5 py-3.5">Tiêu đề</th><th className="px-4 py-3.5">Trạng thái</th><th className="px-4 py-3.5">Đã nộp</th><th className="px-4 py-3.5">Sàng lọc</th><th className="px-4 py-3.5">Phỏng vấn</th><th className="px-4 py-3.5">Offer</th><th className="px-4 py-3.5">Đã nhận</th><th className="px-4 py-3.5">Từ chối</th><th className="px-4 py-3.5">Quan tâm</th><th className="px-4 py-3.5">Lời mời</th><th className="px-5 py-3.5 text-right">Thao tác</th></tr></thead><tbody className="divide-y divide-border">{jobs.map((job) => {const application = applicationByJob.get(job.id); const approved = job.status === "APPROVED"; return <tr key={job.id} className="hover:bg-slate-50/60"><td className="max-w-xs px-5 py-4 font-semibold text-foreground">{job.title}</td><td className="px-4 py-4"><JobStatusBadge status={job.status as JobStatus}/></td>{[application?.submitted, application?.screening, application?.interview, application?.offer, application?.hired, application?.rejected].map((value, index) => <td key={index} className="px-4 py-4 text-muted">{value ?? "—"}</td>)}<td className="px-4 py-4 text-muted">{job.shortlistCount}</td><td className="px-4 py-4 text-muted">{job.invitationCount}</td><td className="px-5 py-4 text-right"><span title={approved ? undefined : "JD phải ở trạng thái Đã duyệt mới tìm ứng viên"}><Button variant="outline" size="sm" disabled={!approved} leftIcon={<Search className="h-3.5 w-3.5" />} onClick={() => navigate(`/hr/jobs/${job.id}/candidates`)}>Tìm ứng viên</Button></span></td></tr>;})}</tbody></table></div></Card>
      )}
    </div>
  );
}

