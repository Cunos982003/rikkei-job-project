import { useMemo } from "react";
import { useNavigate } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import {
  Layers,
  Plus,
  Users,
  Briefcase,
  CheckCircle2,
  Clock,
  Eye,
  Edit3,
  Kanban,
  RefreshCw,
  AlertCircle,
  ArrowRight,
  GraduationCap,
  Lock,
} from "lucide-react";
import { hrJobsApi, type JobListItem } from "@/api/endpoints/hrJobs.api";
import { internshipsApi } from "@/api/endpoints/internships.api";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/common/Button";
import { JobStatusBadge } from "@/components/hr/JobStatusBadge";
import { Skeleton } from "@/components/ui/skeleton";

export default function HrIocPage() {
  const navigate = useNavigate();

  const {
    data: jobsRes,
    isLoading: isJobsLoading,
    isError: isJobsError,
    refetch: refetchJobs,
    isFetching: isJobsFetching,
  } = useQuery({
    queryKey: ["hr", "ioc", "jobs"],
    queryFn: async () => {
      const res = await hrJobsApi.getMyJobs({ page: 0, size: 100 });
      return res.data;
    },
    staleTime: 30_000,
  });

  const { data: internsRes } = useQuery({
    queryKey: ["company", "interns"],
    queryFn: () => internshipsApi.getCompanyInterns(),
    staleTime: 30_000,
  });

  const internshipJobs = useMemo<JobListItem[]>(() => {
    const items = jobsRes?.items ?? [];
    return items.filter((job) => job.type === "INTERNSHIP");
  }, [jobsRes]);

  const internsCount = internsRes?.data?.length ?? 0;

  const stats = useMemo(() => {
    const approved = internshipJobs.filter((j) => j.status === "APPROVED").length;
    const pending = internshipJobs.filter((j) => j.status === "PENDING").length;
    return {
      totalJobs: internshipJobs.length,
      approved,
      pending,
      totalInterns: internsCount,
    };
  }, [internshipJobs, internsCount]);

  return (
    <div className="container mx-auto py-8 px-4 max-w-6xl space-y-6">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div className="flex items-start gap-3">
          <div className="h-11 w-11 rounded-xl bg-primary-light border border-primary-border flex items-center justify-center shrink-0">
            <Layers className="w-6 h-6 text-primary" />
          </div>
          <div>
            <h1 className="text-2xl font-bold text-foreground">Đợt thực tập IOC</h1>
            <p className="text-sm text-muted mt-0.5">
              Đăng ký tiếp nhận sinh viên theo các đợt thực tập Rikkei và quản lý nhu cầu thực tập của doanh nghiệp.
            </p>
          </div>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <Button
            variant="outline"
            size="sm"
            onClick={() => navigate("/hr/interns")}
          >
            <Users className="w-4 h-4 mr-1.5" />
            Thực tập sinh của tôi ({stats.totalInterns})
          </Button>
          <Button
            size="sm"
            onClick={() => navigate("/hr/jobs/new?type=INTERNSHIP")}
          >
            <Plus className="w-4 h-4 mr-1.5" />
            Đăng ký tiếp nhận sinh viên
          </Button>
        </div>
      </div>

      {/* KPI Cards */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
        <Card className="border-border">
          <CardContent className="p-4 flex items-center justify-between">
            <div>
              <p className="text-xs font-medium text-muted">Tin nhu cầu thực tập</p>
              <p className="text-2xl font-bold text-foreground mt-1">{stats.totalJobs}</p>
            </div>
            <div className="h-10 w-10 rounded-lg bg-slate-100 flex items-center justify-center text-slate-600">
              <Briefcase className="w-5 h-5" />
            </div>
          </CardContent>
        </Card>

        <Card className="border-border">
          <CardContent className="p-4 flex items-center justify-between">
            <div>
              <p className="text-xs font-medium text-muted">Đang mở tuyển (Đã duyệt)</p>
              <p className="text-2xl font-bold text-emerald-600 mt-1">{stats.approved}</p>
            </div>
            <div className="h-10 w-10 rounded-lg bg-emerald-50 flex items-center justify-center text-emerald-600">
              <CheckCircle2 className="w-5 h-5" />
            </div>
          </CardContent>
        </Card>

        <Card className="border-border">
          <CardContent className="p-4 flex items-center justify-between">
            <div>
              <p className="text-xs font-medium text-muted">Chờ cán bộ duyệt</p>
              <p className="text-2xl font-bold text-amber-600 mt-1">{stats.pending}</p>
            </div>
            <div className="h-10 w-10 rounded-lg bg-amber-50 flex items-center justify-center text-amber-600">
              <Clock className="w-5 h-5" />
            </div>
          </CardContent>
        </Card>

        <Card
          className="border-border cursor-pointer hover:border-primary/40 transition-colors"
          onClick={() => navigate("/hr/interns")}
        >
          <CardContent className="p-4 flex items-center justify-between">
            <div>
              <p className="text-xs font-medium text-muted">Thực tập sinh đang tiếp nhận</p>
              <p className="text-2xl font-bold text-primary mt-1">{stats.totalInterns}</p>
            </div>
            <div className="h-10 w-10 rounded-lg bg-primary-light flex items-center justify-center text-primary">
              <GraduationCap className="w-5 h-5" />
            </div>
          </CardContent>
        </Card>
      </div>

      {/* Quy trình phối hợp IOC */}
      <Card className="border-primary-border bg-gradient-to-r from-primary-light/40 via-surface to-surface">
        <CardContent className="p-5">
          <div className="flex flex-col md:flex-row md:items-center justify-between gap-4">
            <div className="space-y-1">
              <h2 className="text-sm font-semibold text-foreground">
                Quy trình tiếp nhận sinh viên thực tập IOC
              </h2>
              <p className="text-xs text-muted">
                1. Đăng tin nhu cầu thực tập (chọn loại Thực tập &amp; đợt dự kiến) → 2. Tuyển chọn ứng viên &amp; nhận việc → 3. Cán bộ vận hành ghép vào đợt IOC và theo dõi tiến độ tại mục Thực tập sinh của tôi.
              </p>
            </div>
            <Button
              variant="outline"
              size="sm"
              className="shrink-0"
              onClick={() => navigate("/hr/jobs/new?type=INTERNSHIP")}
            >
              Tạo tin thực tập ngay
              <ArrowRight className="w-4 h-4 ml-1.5" />
            </Button>
          </div>
        </CardContent>
      </Card>

      {/* Danh sách tin nhu cầu thực tập */}
      <Card className="border-border overflow-hidden">
        <CardHeader className="bg-slate-50/70 border-b border-border py-3 px-5 flex flex-row items-center justify-between">
          <CardTitle className="text-sm font-semibold text-foreground">
            Danh sách tin đăng nhu cầu thực tập ({internshipJobs.length})
          </CardTitle>
          <button
            type="button"
            onClick={() => refetchJobs()}
            disabled={isJobsFetching}
            className="inline-flex items-center gap-1.5 text-xs font-medium text-muted hover:text-foreground disabled:opacity-50"
          >
            <RefreshCw className={`w-3.5 h-3.5 ${isJobsFetching ? "animate-spin" : ""}`} />
            Làm mới
          </button>
        </CardHeader>

        <CardContent className="p-0">
          {isJobsLoading ? (
            <div className="p-5 space-y-3">
              <Skeleton className="h-14 w-full rounded-lg" />
              <Skeleton className="h-14 w-full rounded-lg" />
            </div>
          ) : isJobsError ? (
            <div className="p-10 text-center space-y-3">
              <AlertCircle className="w-9 h-9 text-red-500 mx-auto" />
              <p className="text-sm font-medium text-foreground">
                Không thể tải danh sách nhu cầu thực tập
              </p>
              <Button variant="outline" size="sm" onClick={() => refetchJobs()}>
                Thử lại
              </Button>
            </div>
          ) : internshipJobs.length === 0 ? (
            <div className="p-10 text-center space-y-3">
              <Layers className="w-11 h-11 text-slate-300 mx-auto" />
              <div>
                <h3 className="text-base font-semibold text-foreground">
                  Chưa có tin đăng nhu cầu thực tập nào
                </h3>
                <p className="text-sm text-muted mt-1">
                  Hãy tạo tin tuyển dụng loại Thực tập (Internship) để đăng ký tiếp nhận sinh viên theo đợt IOC.
                </p>
              </div>
              <Button
                size="sm"
                onClick={() => navigate("/hr/jobs/new?type=INTERNSHIP")}
              >
                <Plus className="w-4 h-4 mr-1.5" />
                Đăng ký tiếp nhận sinh viên
              </Button>
            </div>
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-sm text-left">
                <thead className="bg-slate-50/70 border-b border-border text-xs uppercase text-muted">
                  <tr>
                    <th className="py-3 px-4">Vị trí / Tiêu đề</th>
                    <th className="py-3 px-4">Địa điểm</th>
                    <th className="py-3 px-4 text-center">Số lượng</th>
                    <th className="py-3 px-4">Hạn nộp</th>
                    <th className="py-3 px-4">Trạng thái</th>
                    <th className="py-3 px-4 text-right">Thao tác</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-border">
                  {internshipJobs.map((job) => {
                    const isLockedPrivate = job.visibility === "PRIVATE" && job.status === "APPROVED";
                    return (
                    <tr key={job.id} className="hover:bg-slate-50/60 transition-colors">
                      <td className="py-3 px-4">
                        <div className="flex flex-wrap items-center gap-1.5">
                          <span className="font-semibold text-foreground">{job.title}</span>
                          {job.visibility === "PRIVATE" && (
                            <span className="inline-flex items-center gap-1 px-1.5 py-0.5 rounded bg-indigo-50 text-indigo-700 border border-indigo-200 text-[10px] font-semibold">
                              {isLockedPrivate && <Lock className="w-2.5 h-2.5" />}
                              Nội bộ
                            </span>
                          )}
                        </div>
                        <div className="text-xs text-muted">{job.position}</div>
                      </td>
                      <td className="py-3 px-4 text-muted">
                        {job.city || "Chưa cập nhật"}
                      </td>
                      <td className="py-3 px-4 text-center font-medium text-foreground">
                        {job.quantity}
                      </td>
                      <td className="py-3 px-4 text-muted">
                        {job.deadline
                          ? new Date(job.deadline).toLocaleDateString("vi-VN")
                          : "—"}
                      </td>
                      <td className="py-3 px-4">
                        <JobStatusBadge status={job.status} />
                      </td>
                      <td className="py-3 px-4 text-right">
                        <div className="inline-flex items-center gap-1.5">
                          <button
                            type="button"
                            onClick={() => navigate(`/hr/jobs/${job.id}`)}
                            className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg text-xs font-medium border border-border bg-surface hover:bg-slate-50 text-foreground cursor-pointer"
                            title="Xem chi tiết JD & học viên thực tập"
                          >
                            <Eye className="w-3.5 h-3.5" />
                            Chi tiết
                          </button>
                          {!isLockedPrivate && (
                            <button
                              type="button"
                              onClick={() => navigate(`/hr/jobs/${job.id}/edit`)}
                              className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg text-xs font-medium border border-border bg-surface hover:bg-slate-50 text-foreground cursor-pointer"
                              title="Chỉnh sửa JD"
                            >
                              <Edit3 className="w-3.5 h-3.5" />
                              Sửa
                            </button>
                          )}
                          <button
                            type="button"
                            onClick={() => navigate(`/hr/jobs/${job.id}/board`)}
                            className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg text-xs font-medium border border-primary-border bg-primary-light text-primary hover:bg-primary/10 cursor-pointer"
                            title="Mở bảng tuyển dụng"
                          >
                            <Kanban className="w-3.5 h-3.5" />
                            Board
                          </button>
                        </div>
                      </td>
                    </tr>
                  );})}
                </tbody>
              </table>
            </div>
          )}
        </CardContent>
      </Card>
    </div>
  );
}
