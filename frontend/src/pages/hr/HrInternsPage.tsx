import { useMemo, useState } from "react";
import { useNavigate } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import {
  Users,
  ChevronRight,
  Clock,
  CheckCircle2,
  AlertCircle,
  RefreshCw,
  Layers,
  Briefcase,
  CalendarDays,
  ExternalLink,
  ShieldCheck,
  Globe,
  FolderOpen,
  Search,
} from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { internshipsApi } from "@/api/endpoints/internships.api";
import { hrJobsApi } from "@/api/endpoints/hrJobs.api";
import { internalProposalsApi } from "@/api/endpoints/internalProposals.api";
import type { CompanyIntern } from "@/api/types/internship";

interface JobGroup {
  jobKey: string;
  jobId?: string;
  jobTitle: string;
  jobPosition?: string | null;
  jobVisibility?: string | null;
  mentorEmails: string[];
  interns: CompanyIntern[];
}

interface BatchGroup {
  batchKey: string;
  batchId: string;
  batchName: string;
  startDate?: string | null;
  endDate?: string | null;
  durationWeeks?: number | null;
  status?: string | null;
  jobs: JobGroup[];
  totalInterns: number;
}

function formatDateVi(value?: string | null): string {
  if (!value) return "";
  const d = new Date(value.slice(0, 10) + "T00:00:00");
  if (Number.isNaN(d.getTime())) return value;
  return d.toLocaleDateString("vi-VN");
}

export default function HrInternsPage() {
  const navigate = useNavigate();
  const [selectedBatchKey, setSelectedBatchKey] = useState<string | null>(null);
  const [selectedJobKey, setSelectedJobKey] = useState<string | null>(null);
  const [searchQuery, setSearchQuery] = useState("");
  const [statusFilter, setStatusFilter] = useState<"ALL" | "ACTIVE" | "COMPLETED">("ALL");
  const [sortBy, setSortBy] = useState<"name_asc" | "name_desc" | "batch_asc">("name_asc");

  const { data, isLoading, isError, refetch, isFetching } = useQuery({
    queryKey: ["company", "interns"],
    queryFn: () => internshipsApi.getCompanyInterns(),
    staleTime: 30_000,
  });

  const { data: myJobsRes } = useQuery({
    queryKey: ["hr", "jobs", "for-intern-grouping"],
    queryFn: () => hrJobsApi.getMyJobs({ size: 200 }),
    staleTime: 60_000,
  });

  const { data: batchesRes } = useQuery({
    queryKey: ["ioc-batches-for-hr-interns"],
    queryFn: () => internalProposalsApi.listIocBatches(),
    staleTime: 60_000,
  });

  const rawInterns = useMemo(() => data?.data ?? [], [data]);
  const interns = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    const list = rawInterns.filter((intern) => {
      if (statusFilter !== "ALL") {
        const st = (intern.status || "ACTIVE").toUpperCase();
        if (statusFilter === "COMPLETED" && st !== "COMPLETED") return false;
        if (statusFilter === "ACTIVE" && st === "COMPLETED") return false;
      }
      if (!q) return true;
      return [
        intern.internName,
        intern.candidateName,
        intern.candidateEmail,
        intern.jobTitle,
        intern.jobPosition,
        intern.batchId,
        intern.batchName,
        intern.mentorEmail,
      ]
        .filter(Boolean)
        .join(" ")
        .toLowerCase()
        .includes(q);
    });
    list.sort((a, b) => {
      const nameA = a.internName || a.candidateName || "";
      const nameB = b.internName || b.candidateName || "";
      if (sortBy === "name_desc") return nameB.localeCompare(nameA, "vi");
      if (sortBy === "batch_asc") return (a.batchId || "").localeCompare(b.batchId || "", "vi");
      return nameA.localeCompare(nameB, "vi");
    });
    return list;
  }, [rawInterns, searchQuery, statusFilter, sortBy]);
  const myJobsMap = useMemo(() => {
    const map = new Map<string, { title: string; position?: string; visibility?: string }>();
    for (const j of myJobsRes?.data?.items ?? []) {
      map.set(j.id, { title: j.title, position: j.position, visibility: j.visibility });
    }
    return map;
  }, [myJobsRes]);

  const batchMetaMap = useMemo(() => {
    const map = new Map<
      string,
      { name: string; startDate?: string | null; endDate?: string | null; durationWeeks?: number | null; status?: string | null }
    >();
    for (const b of batchesRes?.data ?? []) {
      map.set(b.id.trim().toLowerCase(), {
        name: b.name,
        startDate: b.startDate,
        endDate: b.endDate,
        durationWeeks: b.durationWeeks,
        status: b.status,
      });
    }
    return map;
  }, [batchesRes]);

  const batchGroups: BatchGroup[] = useMemo(() => {
    const byBatch = new Map<
      string,
      {
        batchId: string;
        batchName: string;
        jobsMap: Map<string, JobGroup>;
        totalInterns: number;
      }
    >();

    for (const intern of interns) {
      const rawBatchId = (intern.batchId || "UNASSIGNED").trim();
      const batchKey = rawBatchId.toLowerCase();
      const batchMeta = batchMetaMap.get(batchKey);
      const batchName = batchMeta?.name || intern.batchName || rawBatchId;

      if (!byBatch.has(batchKey)) {
        byBatch.set(batchKey, {
          batchId: rawBatchId,
          batchName,
          jobsMap: new Map(),
          totalInterns: 0,
        });
      }
      const batchEntry = byBatch.get(batchKey)!;
      batchEntry.totalInterns += 1;

      const jobKey = intern.jobId || "UNKNOWN_JOB";
      const jobFallback = intern.jobId ? myJobsMap.get(intern.jobId) : undefined;
      const resolvedJobTitle =
        intern.jobTitle ||
        jobFallback?.title ||
        (intern.jobId ? `JD #${intern.jobId.slice(0, 8)}` : "Chưa gắn JD");
      const resolvedJobPosition = intern.jobPosition || jobFallback?.position || null;
      const resolvedVisibility = intern.jobVisibility || jobFallback?.visibility || null;

      if (!batchEntry.jobsMap.has(jobKey)) {
        batchEntry.jobsMap.set(jobKey, {
          jobKey,
          jobId: intern.jobId,
          jobTitle: resolvedJobTitle,
          jobPosition: resolvedJobPosition,
          jobVisibility: resolvedVisibility,
          mentorEmails: [],
          interns: [],
        });
      }
      const jobEntry = batchEntry.jobsMap.get(jobKey)!;
      jobEntry.interns.push(intern);
      if (intern.mentorEmail && !jobEntry.mentorEmails.includes(intern.mentorEmail)) {
        jobEntry.mentorEmails.push(intern.mentorEmail);
      }
    }

    return Array.from(byBatch.entries())
      .map(([batchKey, entry]) => {
        const meta = batchMetaMap.get(batchKey);
        return {
          batchKey,
          batchId: entry.batchId,
          batchName: entry.batchName,
          startDate: meta?.startDate,
          endDate: meta?.endDate,
          durationWeeks: meta?.durationWeeks,
          status: meta?.status,
          jobs: Array.from(entry.jobsMap.values()).sort((a, b) =>
            a.jobTitle.localeCompare(b.jobTitle, "vi")
          ),
          totalInterns: entry.totalInterns,
        };
      })
      .sort((a, b) => a.batchId.localeCompare(b.batchId, "vi"));
  }, [interns, myJobsMap, batchMetaMap]);

  const activeBatch = useMemo(
    () => (selectedBatchKey ? batchGroups.find((b) => b.batchKey === selectedBatchKey) ?? null : null),
    [batchGroups, selectedBatchKey]
  );

  const activeJob = useMemo(
    () => (activeBatch && selectedJobKey ? activeBatch.jobs.find((j) => j.jobKey === selectedJobKey) ?? null : null),
    [activeBatch, selectedJobKey]
  );

  return (
    <div className="container mx-auto py-8 px-4 max-w-6xl space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <div className="flex items-center gap-2">
            <Users className="w-6 h-6 text-red-600" />
            <h1 className="text-2xl font-bold text-gray-800">Thực tập sinh của tôi</h1>
          </div>
          <p className="text-sm text-slate-500 mt-1">
            Chọn <strong>Đợt thực tập IOC</strong> trước, sau đó chọn <strong>JD thực tập</strong> để xem danh sách sinh viên thuộc từng nhóm JD.
          </p>
        </div>
        <button
          type="button"
          onClick={() => refetch()}
          disabled={isFetching}
          className="inline-flex items-center gap-2 rounded-lg border border-border bg-white px-3 py-1.5 text-sm font-medium text-foreground hover:bg-slate-50 disabled:opacity-50 self-start sm:self-auto"
        >
          <RefreshCw className={`h-4 w-4 ${isFetching ? "animate-spin" : ""}`} />
          Làm mới
        </button>
      </div>

      {isLoading ? (
        <div className="space-y-3">
          <Skeleton className="h-28 w-full rounded-xl" />
          <Skeleton className="h-28 w-full rounded-xl" />
        </div>
      ) : isError ? (
        <div className="text-center p-10 bg-white rounded-xl border border-red-200 space-y-3">
          <AlertCircle className="w-10 h-10 text-red-500 mx-auto" />
          <p className="text-sm font-medium text-gray-900">Không thể tải danh sách thực tập sinh</p>
          <button
            type="button"
            onClick={() => refetch()}
            className="px-4 py-1.5 text-xs bg-red-600 text-white rounded-lg hover:bg-red-700"
          >
            Thử lại
          </button>
        </div>
      ) : rawInterns.length === 0 ? (
        <div className="text-center p-10 bg-white rounded-xl border border-dashed border-gray-300">
          <Users className="w-12 h-12 text-gray-400 mx-auto mb-3" />
          <h3 className="text-lg font-medium text-gray-900">Chưa có thực tập sinh nào</h3>
          <p className="text-gray-500 mt-1">
            Doanh nghiệp chưa có ứng viên nào được ghép vào đợt thực tập IOC.
          </p>
        </div>
      ) : (
        <div className="space-y-6">
          {/* Thanh tìm kiếm, lọc trạng thái và sắp xếp */}
          <div className="flex flex-col sm:flex-row gap-2.5 bg-surface p-3 rounded-xl border border-border">
            <div className="relative flex-1">
              <Search className="absolute left-3 top-1/2 -translate-y-1/2 h-4 w-4 text-muted pointer-events-none" />
              <input
                type="text"
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
                placeholder="Tìm sinh viên, email, vị trí JD, đợt IOC, mentor..."
                className="w-full pl-9 pr-3 py-2 text-xs rounded-lg border border-border bg-background text-foreground placeholder:text-muted outline-none focus:border-primary"
              />
            </div>
            <select
              aria-label="Lọc trạng thái thực tập"
              value={statusFilter}
              onChange={(e) => setStatusFilter(e.target.value as typeof statusFilter)}
              className="rounded-lg border border-border bg-background px-3 py-2 text-xs text-foreground outline-none focus:border-primary"
            >
              <option value="ALL">Tất cả trạng thái</option>
              <option value="ACTIVE">Đang thực tập</option>
              <option value="COMPLETED">Đã hoàn thành</option>
            </select>
            <select
              aria-label="Sắp xếp thực tập sinh"
              value={sortBy}
              onChange={(e) => setSortBy(e.target.value as typeof sortBy)}
              className="rounded-lg border border-border bg-background px-3 py-2 text-xs text-foreground outline-none focus:border-primary"
            >
              <option value="name_asc">Tên A → Z</option>
              <option value="name_desc">Tên Z → A</option>
              <option value="batch_asc">Theo đợt IOC</option>
            </select>
          </div>

          {interns.length === 0 ? (
            <div className="text-center p-8 bg-surface rounded-xl border border-dashed border-border text-sm text-muted">
              Không tìm thấy thực tập sinh phù hợp với bộ lọc hiện tại.
            </div>
          ) : null}

          {/* KHUNG 1: CHỌN ĐỢT THỰC TẬP IOC */}
          <Card className="border-slate-200">
            <CardHeader className="bg-slate-50/80 border-b border-slate-200 py-3.5 px-5">
              <div className="flex items-center justify-between gap-2">
                <CardTitle className="text-sm font-semibold text-slate-800 flex items-center gap-2">
                  <span className="inline-flex h-5 w-5 items-center justify-center rounded-full bg-red-600 text-white text-xs font-bold">
                    1
                  </span>
                  Khung Đợt thực tập IOC ({batchGroups.length} đợt • {interns.length} thực tập sinh)
                </CardTitle>
                {activeBatch && (
                  <button
                    type="button"
                    onClick={() => {
                      setSelectedBatchKey(null);
                      setSelectedJobKey(null);
                    }}
                    className="text-xs font-medium text-slate-500 hover:text-slate-800 underline cursor-pointer"
                  >
                    Bỏ chọn đợt
                  </button>
                )}
              </div>
            </CardHeader>
            <CardContent className="p-4">
              <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-3">
                {batchGroups.map((batch) => {
                  const isSelected = activeBatch?.batchKey === batch.batchKey;
                  return (
                    <button
                      key={batch.batchKey}
                      type="button"
                      onClick={() => {
                        setSelectedBatchKey(batch.batchKey);
                        // Nếu đợt chỉ có 1 JD, có thể chọn sẵn JD đó để thao tác nhanh nhưng vẫn hiển thị khung JD rõ ràng
                        setSelectedJobKey(batch.jobs.length === 1 ? batch.jobs[0].jobKey : null);
                      }}
                      className={`text-left rounded-xl border p-4 transition-all cursor-pointer space-y-2.5 ${
                        isSelected
                          ? "border-red-600 bg-red-50/50 ring-2 ring-red-500/15 shadow-xs"
                          : "border-slate-200 bg-white hover:border-red-300 hover:bg-slate-50/70"
                      }`}
                    >
                      <div className="flex items-start justify-between gap-2">
                        <div className="min-w-0">
                          <div className="flex items-center gap-1.5">
                            <Layers className="h-4 w-4 text-red-600 shrink-0" />
                            <span className="text-xs font-mono font-bold text-red-700 truncate">
                              {batch.batchId}
                            </span>
                          </div>
                          <p className="text-sm font-semibold text-slate-900 mt-1 line-clamp-1">
                            {batch.batchName}
                          </p>
                        </div>
                        <Badge variant="outline" className="bg-white text-slate-700 border-slate-200 shrink-0">
                          {batch.totalInterns} SV
                        </Badge>
                      </div>

                      <div className="flex flex-wrap items-center justify-between gap-2 text-xs text-slate-500 pt-2 border-t border-slate-100">
                        <span className="inline-flex items-center gap-1">
                          <Briefcase className="h-3.5 w-3.5 text-slate-400" />
                          {batch.jobs.length} JD thực tập
                        </span>
                        {batch.startDate && batch.endDate ? (
                          <span className="inline-flex items-center gap-1">
                            <CalendarDays className="h-3.5 w-3.5 text-slate-400" />
                            {formatDateVi(batch.startDate)} → {formatDateVi(batch.endDate)}
                            {batch.durationWeeks ? ` (${batch.durationWeeks}t)` : ""}
                          </span>
                        ) : null}
                      </div>
                    </button>
                  );
                })}
              </div>
            </CardContent>
          </Card>

          {/* PROMPT NẾU CHƯA CHỌN ĐỢT */}
          {!activeBatch ? (
            <div className="text-center py-12 px-6 bg-slate-50/60 rounded-xl border border-dashed border-slate-300 space-y-2">
              <FolderOpen className="w-10 h-10 text-slate-400 mx-auto" />
              <p className="text-sm font-semibold text-slate-800">
                Vui lòng chọn một Đợt thực tập IOC ở khung phía trên
              </p>
              <p className="text-xs text-slate-500 max-w-md mx-auto">
                Hệ thống sẽ hiển thị các nhóm JD trong đợt thực tập đó và danh sách thực tập sinh tương ứng theo từng JD.
              </p>
            </div>
          ) : (
            <>
              {/* KHUNG 2: CHỌN JD TRONG ĐỢT ĐÃ CHỌN */}
              <Card className="border-slate-200">
                <CardHeader className="bg-slate-50/80 border-b border-slate-200 py-3.5 px-5">
                  <CardTitle className="text-sm font-semibold text-slate-800 flex flex-wrap items-center gap-2">
                    <span className="inline-flex h-5 w-5 items-center justify-center rounded-full bg-indigo-600 text-white text-xs font-bold">
                      2
                    </span>
                    <span>
                      Các JD trong đợt <strong className="text-indigo-700">{activeBatch.batchName}</strong> ({activeBatch.jobs.length} JD)
                    </span>
                  </CardTitle>
                </CardHeader>
                <CardContent className="p-4">
                  <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
                    {activeBatch.jobs.map((job) => {
                      const isSelected = activeJob?.jobKey === job.jobKey;
                      const isPrivate = job.jobVisibility === "PRIVATE";
                      return (
                        <div
                          key={job.jobKey}
                          role="button"
                          tabIndex={0}
                          onClick={() => setSelectedJobKey(job.jobKey)}
                          onKeyDown={(e) => {
                            if (e.key === "Enter" || e.key === " ") {
                              e.preventDefault();
                              setSelectedJobKey(job.jobKey);
                            }
                          }}
                          className={`rounded-xl border p-4 transition-all cursor-pointer space-y-2 ${
                            isSelected
                              ? "border-indigo-600 bg-indigo-50/60 ring-2 ring-indigo-500/15 shadow-xs"
                              : "border-slate-200 bg-white hover:border-indigo-300 hover:bg-slate-50/70"
                          }`}
                        >
                          <div className="flex items-start justify-between gap-2">
                            <div className="min-w-0">
                              <div className="flex flex-wrap items-center gap-1.5">
                                <span
                                  className={`inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[11px] font-semibold border ${
                                    isPrivate
                                      ? "bg-indigo-50 text-indigo-700 border-indigo-200"
                                      : "bg-slate-100 text-slate-700 border-slate-200"
                                  }`}
                                >
                                  {isPrivate ? (
                                    <ShieldCheck className="h-3 w-3" />
                                  ) : (
                                    <Globe className="h-3 w-3" />
                                  )}
                                  {isPrivate ? "JD Nội bộ (Private)" : "JD Công khai"}
                                </span>
                                <Badge variant="outline" className="bg-white text-slate-700 border-slate-200">
                                  {job.interns.length} sinh viên
                                </Badge>
                              </div>
                              <p className="text-sm font-bold text-slate-900 mt-1.5">{job.jobTitle}</p>
                              {job.jobPosition && (
                                <p className="text-xs text-slate-500 mt-0.5">Vị trí: {job.jobPosition}</p>
                              )}
                            </div>
                            {job.jobId && (
                              <button
                                type="button"
                                onClick={(e) => {
                                  e.stopPropagation();
                                  navigate(`/hr/jobs/${job.jobId}`);
                                }}
                                className="inline-flex items-center gap-1 text-xs font-medium text-indigo-700 hover:underline shrink-0 cursor-pointer"
                              >
                                Xem JD
                                <ExternalLink className="h-3 w-3" />
                              </button>
                            )}
                          </div>

                          <div className="text-xs text-slate-500 pt-1.5 border-t border-slate-100 truncate">
                            Mentor: {job.mentorEmails.length > 0 ? job.mentorEmails.join(", ") : "Chưa phân công"}
                          </div>
                        </div>
                      );
                    })}
                  </div>
                </CardContent>
              </Card>

              {/* KHUNG 3: DANH SÁCH SINH VIÊN THUỘC JD ĐÃ CHỌN */}
              {!activeJob ? (
                <div className="text-center py-10 px-6 bg-slate-50/60 rounded-xl border border-dashed border-slate-300 space-y-1.5">
                  <Briefcase className="w-8 h-8 text-slate-400 mx-auto" />
                  <p className="text-sm font-semibold text-slate-800">
                    Chọn một JD ở bước 2 để xem danh sách thực tập sinh
                  </p>
                </div>
              ) : (
                <Card className="border-slate-200 overflow-hidden">
                  <CardHeader className="bg-slate-50 border-b border-slate-200 py-3.5 px-5 flex flex-col sm:flex-row sm:items-center justify-between gap-2">
                    <CardTitle className="text-sm font-semibold text-slate-800 flex items-center gap-2">
                      <span className="inline-flex h-5 w-5 items-center justify-center rounded-full bg-emerald-600 text-white text-xs font-bold">
                        3
                      </span>
                      <span>
                        Danh sách thực tập sinh — <strong className="text-slate-900">{activeJob.jobTitle}</strong> ({activeJob.interns.length})
                      </span>
                    </CardTitle>
                    {activeJob.jobId && (
                      <button
                        type="button"
                        onClick={() => navigate(`/hr/jobs/${activeJob.jobId}`)}
                        className="inline-flex items-center gap-1.5 text-xs font-semibold text-red-600 hover:underline cursor-pointer"
                      >
                        Xem kỹ năng &amp; Khiếu nại vi phạm trên JD
                        <ExternalLink className="h-3.5 w-3.5" />
                      </button>
                    )}
                  </CardHeader>
                  <CardContent className="p-0">
                    <div className="overflow-x-auto">
                      <table className="w-full text-sm text-left">
                        <thead className="bg-slate-50/70 border-b border-slate-200 text-xs uppercase text-slate-500">
                          <tr>
                            <th className="py-3 px-4">Thực tập sinh</th>
                            <th className="py-3 px-4">Đợt thực tập</th>
                            <th className="py-3 px-4">Mentor</th>
                            <th className="py-3 px-4 text-center">Task nghiệm thu</th>
                            <th className="py-3 px-4 text-center">Điểm tạm</th>
                            <th className="py-3 px-4">Trạng thái</th>
                            <th className="py-3 px-4 text-right">Chi tiết</th>
                          </tr>
                        </thead>
                        <tbody className="divide-y divide-slate-200">
                          {activeJob.interns.map((intern) => {
                            const name = intern.internName || intern.candidateName || "Thực tập sinh";
                            const score = intern.finalScore ?? intern.currentScore;
                            const scale = score != null && Number(score) > 10 ? 100 : 10;
                            const isDone =
                              intern.status === "Đã có điểm" ||
                              intern.status === "COMPLETED" ||
                              intern.status === "Đã hoàn thành";

                            return (
                              <tr
                                key={intern.placementId || `${intern.jobId}-${intern.userId}`}
                                onClick={() => navigate(`/hr/interns/${intern.userId}`)}
                                className="hover:bg-slate-50 cursor-pointer transition-colors"
                              >
                                <td className="py-3 px-4">
                                  <div className="font-semibold text-slate-800">{name}</div>
                                  {intern.candidateEmail && (
                                    <div className="text-xs text-slate-500">{intern.candidateEmail}</div>
                                  )}
                                </td>
                                <td className="py-3 px-4">
                                  <div className="font-medium text-slate-700">{activeBatch.batchName}</div>
                                  <div className="text-xs text-slate-400 font-mono">{activeBatch.batchId}</div>
                                </td>
                                <td className="py-3 px-4 text-slate-600">
                                  {intern.mentorEmail || "Chưa phân công"}
                                </td>
                                <td className="py-3 px-4 text-center font-semibold text-blue-600">
                                  {intern.acceptedTasksCount ?? 0}
                                </td>
                                <td className="py-3 px-4 text-center font-semibold text-slate-800">
                                  {score != null ? `${Number(score)}/${scale}` : "—"}
                                </td>
                                <td className="py-3 px-4">
                                  <Badge
                                    variant="outline"
                                    className={
                                      isDone
                                        ? "bg-green-50 text-green-700 border-green-200 gap-1"
                                        : "bg-yellow-50 text-yellow-700 border-yellow-200 gap-1"
                                    }
                                  >
                                    {isDone ? <CheckCircle2 className="w-3 h-3" /> : <Clock className="w-3 h-3" />}
                                    {intern.status || "Đang thực tập"}
                                  </Badge>
                                </td>
                                <td className="py-3 px-4 text-right">
                                  <ChevronRight className="w-4 h-4 text-slate-400 inline" />
                                </td>
                              </tr>
                            );
                          })}
                        </tbody>
                      </table>
                    </div>
                  </CardContent>
                </Card>
              )}
            </>
          )}
        </div>
      )}
    </div>
  );
}
