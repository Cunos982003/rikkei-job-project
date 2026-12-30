import { useMemo, useState } from "react";
import { useNavigate } from "react-router-dom";
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Skeleton } from "@/components/ui/skeleton";
import { toast } from "sonner";
import {
  UserPlus,
  ChevronDown,
  Building2,
  CalendarDays,
  Users,
  CheckCircle2,
  AlertCircle,
  Clock,
  Layers,
  History,
  XCircle,
  Plus,
  Pencil,
  Search,
  Send,
  FileText,
} from "lucide-react";
import { internshipsApi, type InternshipBatch } from "@/api/endpoints/internships.api";
import { calcInclusiveWeeks } from "@/api/endpoints/internComplaints.api";
import { Modal } from "@/components/common/Modal";
import { Button } from "@/components/common/Button";
import { shouldToastInCatch } from "@/utils/jobSafety";

export default function StaffPlacementPage() {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [selections, setSelections] = useState<Record<string, string>>({});
  const [isBatchModalOpen, setIsBatchModalOpen] = useState(false);
  const [editingBatch, setEditingBatch] = useState<InternshipBatch | null>(null);
  const [batchCode, setBatchCode] = useState("");
  const [batchName, setBatchName] = useState("");
  const [batchStartDate, setBatchStartDate] = useState("");
  const [batchEndDate, setBatchEndDate] = useState("");
  const [batchStatus, setBatchStatus] = useState<"OPEN" | "IN_PROGRESS" | "CLOSED">("OPEN");
  const [batchDescription, setBatchDescription] = useState("");
  const [historySearch, setHistorySearch] = useState("");
  const [historyStatusFilter, setHistoryStatusFilter] = useState<"ALL" | "ACTIVE" | "COMPLETED" | "CANCELLED">("ALL");
  const [historyBatchFilter, setHistoryBatchFilter] = useState("");
  const [historySort, setHistorySort] = useState<"newest" | "oldest" | "name_asc">("newest");

  const previewWeeks = useMemo(
    () => calcInclusiveWeeks(batchStartDate, batchEndDate),
    [batchStartDate, batchEndDate]
  );

  const openCreateBatch = () => {
    setEditingBatch(null);
    setBatchCode("");
    setBatchName("");
    setBatchStartDate("");
    setBatchEndDate("");
    setBatchStatus("OPEN");
    setBatchDescription("");
    setIsBatchModalOpen(true);
  };

  const openEditBatch = (b: InternshipBatch) => {
    setEditingBatch(b);
    setBatchCode(b.batchCode || b.batchId);
    setBatchName(b.name);
    setBatchStartDate(b.startDate ? b.startDate.slice(0, 10) : "");
    setBatchEndDate(b.endDate ? b.endDate.slice(0, 10) : "");
    setBatchStatus((b.status as "OPEN" | "IN_PROGRESS" | "CLOSED") || "OPEN");
    setBatchDescription(b.description || "");
    setIsBatchModalOpen(true);
  };

  const saveBatchMutation = useMutation({
    mutationFn: async () => {
      if (!batchName.trim() || !batchStartDate || !batchEndDate) {
        throw new Error("Vui lòng nhập đầy đủ tên đợt, ngày bắt đầu và ngày kết thúc");
      }
      if (editingBatch?.recordId) {
        return internshipsApi.updateInternshipBatch(editingBatch.recordId, {
          name: batchName.trim(),
          startDate: batchStartDate,
          endDate: batchEndDate,
          status: batchStatus,
          description: batchDescription.trim() || undefined,
        });
      }
      if (!batchCode.trim()) {
        throw new Error("Vui lòng nhập mã đợt thực tập (VD: IOC-2027-B1)");
      }
      return internshipsApi.createInternshipBatch({
        batchCode: batchCode.trim().toUpperCase(),
        name: batchName.trim(),
        startDate: batchStartDate,
        endDate: batchEndDate,
        status: batchStatus,
        description: batchDescription.trim() || undefined,
      });
    },
    onSuccess: () => {
      toast.success(editingBatch ? "Đã cập nhật đợt thực tập IOC" : "Đã tạo đợt thực tập IOC mới");
      setIsBatchModalOpen(false);
      queryClient.invalidateQueries({ queryKey: ["staff", "placements", "batches"] });
      queryClient.invalidateQueries({ queryKey: ["internal-proposal-batches"] });
      queryClient.invalidateQueries({ queryKey: ["hr-ioc-batches-lookup"] });
    },
    onError: (err: unknown) => {
      const e = err as { response?: { data?: { message?: string } }; message?: string };
      if (shouldToastInCatch(err)) {
        toast.error(e?.response?.data?.message || e?.message || "Không thể lưu đợt thực tập IOC");
      }
    },
  });

  const toggleBatchStatusMutation = useMutation({
    mutationFn: ({ recordId, nextStatus }: { recordId: string; nextStatus: "OPEN" | "IN_PROGRESS" | "CLOSED" }) =>
      internshipsApi.updateInternshipBatchStatus(recordId, nextStatus),
    onSuccess: () => {
      toast.success("Đã cập nhật trạng thái đợt thực tập");
      queryClient.invalidateQueries({ queryKey: ["staff", "placements", "batches"] });
      queryClient.invalidateQueries({ queryKey: ["internal-proposal-batches"] });
    },
    onError: (err: unknown) => {
      const e = err as { response?: { data?: { message?: string } }; message?: string };
      if (shouldToastInCatch(err)) {
        toast.error(e?.response?.data?.message || "Không thể đổi trạng thái đợt thực tập");
      }
    },
  });

  const {
    data: demandsResponse,
    isLoading,
    isError,
    refetch,
  } = useQuery({
    queryKey: ["staff", "placements"],
    queryFn: () => internshipsApi.getPlacementDemands(),
    staleTime: 60 * 1000,
  });

  const {
    data: historyResponse,
    isLoading: isHistoryLoading,
  } = useQuery({
    queryKey: ["staff", "placements", "history"],
    queryFn: () => internshipsApi.getPlacementHistory(),
    staleTime: 30 * 1000,
  });

  const { data: batchesResponse } = useQuery({
    queryKey: ["staff", "placements", "batches"],
    queryFn: () => internshipsApi.getInternshipBatches(),
    staleTime: 60 * 1000,
  });

  const demands = demandsResponse?.data ?? [];
  const rawHistoryItems = useMemo(() => historyResponse?.data ?? [], [historyResponse?.data]);
  const historyItems = useMemo(() => {
    const q = historySearch.trim().toLowerCase();
    const list = rawHistoryItems.filter((item) => {
      if (historyStatusFilter !== "ALL" && item.status !== historyStatusFilter) return false;
      if (historyBatchFilter && item.batchId !== historyBatchFilter) return false;
      if (!q) return true;
      return [
        item.candidateName,
        item.jobTitle,
        item.companyName,
        item.batchId,
      ]
        .filter(Boolean)
        .join(" ")
        .toLowerCase()
        .includes(q);
    });
    list.sort((a, b) => {
      if (historySort === "oldest") {
        return new Date(a.placedAt || 0).getTime() - new Date(b.placedAt || 0).getTime();
      }
      if (historySort === "name_asc") {
        return (a.candidateName || "").localeCompare(b.candidateName || "", "vi");
      }
      return new Date(b.placedAt || 0).getTime() - new Date(a.placedAt || 0).getTime();
    });
    return list;
  }, [rawHistoryItems, historySearch, historyStatusFilter, historyBatchFilter, historySort]);
  const batches = batchesResponse?.data ?? [
    { batchId: "IOC-2026-B1", name: "Đợt IOC Mùa Thu 2026" },
    { batchId: "IOC-2026-B2", name: "Đợt IOC Q2/2026" },
  ];

  const assignMutation = useMutation({
    mutationFn: (payload: { userId: string; jobId: string; batchId: string }) =>
      internshipsApi.assignPlacement(payload),
    onSuccess: (res, variables) => {
      toast.success(res.message || `Đã ghép thành công ứng viên vào ${variables.batchId}`);
      setSelections((prev) => {
        const next = { ...prev };
        delete next[`${variables.jobId}:${variables.userId}`];
        return next;
      });
      queryClient.invalidateQueries({ queryKey: ["staff", "placements"] });
      queryClient.invalidateQueries({ queryKey: ["staff", "placements", "history"] });
    },
    onError: (err: unknown) => {
      const e = err as { response?: { data?: { message?: string } }; message?: string };
      const msg = e?.response?.data?.message || e?.message || "Không thể ghép đợt thực tập cho ứng viên";
      if (shouldToastInCatch(err)) {
        toast.error(msg);
      }
    },
  });

  const cancelMutation = useMutation({
    mutationFn: (placementId: string) => internshipsApi.cancelPlacement(placementId),
    onSuccess: (res) => {
      toast.success(res.message || "Đã hủy ghép đợt thực tập");
      queryClient.invalidateQueries({ queryKey: ["staff", "placements"] });
      queryClient.invalidateQueries({ queryKey: ["staff", "placements", "history"] });
    },
    onError: (err: unknown) => {
      const e = err as { response?: { data?: { message?: string } }; message?: string };
      if (shouldToastInCatch(err)) {
        toast.error(e?.response?.data?.message || e?.message || "Không thể hủy ghép đợt");
      }
    },
  });

  const completeMutation = useMutation({
    mutationFn: (placementId: string) => internshipsApi.completePlacement(placementId),
    onSuccess: (res) => {
      toast.success(res.message || "Đã đánh dấu hoàn thành thực tập");
      queryClient.invalidateQueries({ queryKey: ["staff", "placements"] });
      queryClient.invalidateQueries({ queryKey: ["staff", "placements", "history"] });
    },
    onError: (err: unknown) => {
      const e = err as { response?: { data?: { message?: string } }; message?: string };
      if (shouldToastInCatch(err)) {
        toast.error(e?.response?.data?.message || e?.message || "Không thể đánh dấu hoàn thành");
      }
    },
  });

  const handlePlace = (userId: string, jobId: string, candidateName: string) => {
    const batchId = selections[`${jobId}:${userId}`];
    if (!batchId) {
      toast.warning(`Vui lòng chọn đợt thực tập cho ứng viên ${candidateName} trước khi ghép!`);
      return;
    }
    assignMutation.mutate({ userId, jobId, batchId });
  };

  const totalPendingCandidates = demands.reduce(
    (acc, cur) => acc + (cur.hiredCandidates?.length || 0),
    0
  );

  return (
    <div className="w-full space-y-4">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3 border-b border-border pb-3">
        <div className="flex items-center gap-2.5">
          <div className="bg-primary/10 p-2 rounded-xl text-primary border border-primary/20">
            <UserPlus className="w-5 h-5" />
          </div>
          <div>
            <h1 className="text-xl font-bold text-foreground">Ghép đợt thực tập IOC</h1>
            <p className="text-muted text-xs mt-0.5">
              Phân bổ ứng viên đã trúng tuyển vào các đợt thực tập phù hợp theo yêu cầu của doanh nghiệp.
            </p>
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-2 self-start sm:self-auto">
          <Badge variant="outline" className="bg-primary-light text-primary border-primary-border px-3 py-1 text-xs">
            {totalPendingCandidates} ứng viên đang chờ ghép đợt
          </Badge>
          <Button
            size="sm"
            variant="outline"
            leftIcon={<FileText className="w-4 h-4" />}
            onClick={() => navigate("/staff/internal-proposals")}
          >
            Đề xuất đã gửi
          </Button>
          <Button
            size="sm"
            variant="secondary"
            leftIcon={<Send className="w-4 h-4" />}
            onClick={() => navigate("/staff/internal-proposals/new")}
          >
            Đề xuất JD nội bộ
          </Button>
          <Button size="sm" variant="primary" leftIcon={<Plus className="w-4 h-4" />} onClick={openCreateBatch}>
            Tạo đợt thực tập IOC
          </Button>
        </div>
      </div>

      {/* Quản lý Đợt thực tập IOC (Staff/Admin) */}
      <Card className="shadow-2xs border-border overflow-hidden bg-surface">
        <CardHeader className="bg-background/60 border-b border-border py-3.5 px-5 flex flex-row items-center justify-between">
          <div>
            <CardTitle className="text-base font-semibold text-foreground flex items-center gap-2">
              <CalendarDays className="w-4 h-4 text-primary" />
              Danh mục Đợt thực tập IOC ({batches.length})
            </CardTitle>
            <p className="text-xs text-muted mt-0.5">
              Mentor & HR chọn từ danh sách đợt này; hệ thống tự động quy đổi thời lượng sang số tuần dựa trên ngày bắt đầu – kết thúc.
            </p>
          </div>
          <Button size="sm" variant="outline" leftIcon={<Plus className="w-3.5 h-3.5" />} onClick={openCreateBatch}>
            Thêm đợt mới
          </Button>
        </CardHeader>
        <CardContent className="p-0">
          <div className="overflow-x-auto">
            <table className="w-full text-sm text-left">
              <thead className="bg-background/60 border-b border-border text-xs text-muted uppercase tracking-wider">
                <tr>
                  <th className="py-2.5 px-4 font-semibold">Mã đợt</th>
                  <th className="py-2.5 px-4 font-semibold">Tên đợt thực tập</th>
                  <th className="py-2.5 px-4 font-semibold">Thời gian</th>
                  <th className="py-2.5 px-4 font-semibold text-center">Thời lượng</th>
                  <th className="py-2.5 px-4 font-semibold">Trạng thái</th>
                  <th className="py-2.5 px-4 font-semibold text-right">Thao tác</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-border/60">
                {batches.map((b) => {
                  const wks = b.durationWeeks ?? calcInclusiveWeeks(b.startDate, b.endDate);
                  const isClosed = b.status === "CLOSED";
                  return (
                    <tr key={b.recordId || b.batchId} className="hover:bg-background/60">
                      <td className="py-3 px-4 font-mono text-xs font-semibold text-indigo-700">
                        {b.batchCode || b.batchId}
                      </td>
                      <td className="py-3 px-4">
                        <div className="font-semibold text-foreground">{b.name}</div>
                        {b.description && <div className="text-xs text-muted line-clamp-1">{b.description}</div>}
                      </td>
                      <td className="py-3 px-4 text-xs text-muted whitespace-nowrap">
                        {b.startDate && b.endDate
                          ? `${new Date(b.startDate).toLocaleDateString("vi-VN")} → ${new Date(b.endDate).toLocaleDateString("vi-VN")}`
                          : "Chưa thiết lập ngày"}
                      </td>
                      <td className="py-3 px-4 text-center">
                        <span className="inline-flex items-center px-2 py-0.5 rounded-full bg-indigo-50 text-indigo-700 border border-indigo-200 text-xs font-bold">
                          {wks ? `${wks} tuần` : "—"}
                        </span>
                      </td>
                      <td className="py-3 px-4">
                        <Badge
                          variant="outline"
                          className={
                            isClosed
                              ? "bg-slate-100 text-muted border-border text-xs"
                              : b.status === "IN_PROGRESS"
                                ? "bg-blue-50 text-blue-700 border-blue-200 text-xs"
                                : "bg-emerald-50 text-emerald-700 border-emerald-200 text-xs"
                          }
                        >
                          {isClosed ? "Đã đóng" : b.status === "IN_PROGRESS" ? "Đang diễn ra" : "Đang mở"}
                        </Badge>
                      </td>
                      <td className="py-3 px-4 text-right whitespace-nowrap">
                        {b.recordId ? (
                          <div className="inline-flex items-center gap-2">
                            <button
                              type="button"
                              onClick={() => openEditBatch(b)}
                              className="inline-flex items-center gap-1 text-xs font-medium text-foreground/90 hover:text-primary cursor-pointer"
                            >
                              <Pencil className="w-3.5 h-3.5" /> Sửa
                            </button>
                            <button
                              type="button"
                              disabled={toggleBatchStatusMutation.isPending}
                              onClick={() =>
                                toggleBatchStatusMutation.mutate({
                                  recordId: b.recordId!,
                                  nextStatus: isClosed ? "OPEN" : "CLOSED",
                                })
                              }
                              className={`text-xs font-medium cursor-pointer ${isClosed ? "text-emerald-600 hover:underline" : "text-rose-600 hover:underline"}`}
                            >
                              {isClosed ? "Mở lại" : "Đóng đợt"}
                            </button>
                          </div>
                        ) : (
                          <span className="text-xs text-muted">Mặc định</span>
                        )}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        </CardContent>
      </Card>

      {isLoading ? (
        <div className="space-y-4">
          {[1, 2].map((i) => (
            <Card key={i} className="p-6 space-y-4">
              <Skeleton className="h-6 w-1/3" />
              <Skeleton className="h-4 w-1/2" />
              <div className="space-y-2 pt-2">
                <Skeleton className="h-10 w-full" />
                <Skeleton className="h-10 w-full" />
              </div>
            </Card>
          ))}
        </div>
      ) : isError ? (
        <div className="p-10 text-center space-y-3 bg-surface rounded-2xl border border-border">
          <AlertCircle className="w-10 h-10 text-danger mx-auto" />
          <p className="text-sm text-foreground font-medium">Không thể tải danh sách nhu cầu thực tập</p>
          <button
            onClick={() => refetch()}
            className="px-4 py-1.5 text-xs bg-primary text-white rounded-lg hover:bg-primary-hover transition-colors"
          >
            Thử lại
          </button>
        </div>
      ) : demands.length === 0 || totalPendingCandidates === 0 ? (
        <Card className="p-12 text-center space-y-3 bg-surface border-border">
          <CheckCircle2 className="w-12 h-12 text-emerald-500 mx-auto" />
          <p className="text-base font-semibold text-foreground">Tất cả ứng viên đã được ghép đợt thực tập</p>
          <p className="text-xs text-muted">Hiện không có ứng viên nào đang trong hàng chờ phân bổ.</p>
        </Card>
      ) : (
        <div className="space-y-6">
          {demands.map((demand) => {
            const candidates = demand.hiredCandidates || [];
            if (candidates.length === 0) return null;

            return (
              <Card key={demand.jobId} className="shadow-2xs border-border overflow-hidden bg-surface">
                {/* Header Card */}
                <CardHeader className="bg-slate-900 text-white p-5">
                  <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
                    <div>
                      <CardTitle className="text-base font-semibold text-white flex items-center gap-2">
                        <Building2 className="w-4 h-4 text-red-400" />
                        {demand.title || demand.jobTitle}
                      </CardTitle>
                      <p className="text-xs text-slate-300 mt-1 flex items-center gap-2">
                        <span>{demand.companyName}</span>
                        <span>•</span>
                        <span className="inline-flex items-center gap-1">
                          <CalendarDays className="w-3.5 h-3.5 text-slate-400" /> {demand.durationWeeks ? `${demand.durationWeeks} tuần` : "Chưa rõ thời lượng"}
                        </span>
                      </p>
                    </div>
                    <div className="bg-white/10 border border-white/15 px-3 py-1 rounded-lg text-xs font-medium backdrop-blur-sm flex items-center gap-1.5 self-start sm:self-auto">
                      <Users className="w-3.5 h-3.5 text-primary-light" />
                      {candidates.length} ứng viên chờ ghép
                    </div>
                  </div>
                </CardHeader>

                <CardContent className="p-0">
                  <div className="overflow-x-auto">
                    <table className="w-full text-sm text-left">
                      <thead className="bg-background/60 border-b border-border text-xs text-muted uppercase tracking-wider">
                        <tr>
                          <th className="py-3 px-4 font-semibold">Tên ứng viên</th>
                          <th className="py-3 px-4 font-semibold">Mã đơn trúng tuyển</th>
                          <th className="py-3 px-4 font-semibold">Chọn đợt thực tập</th>
                          <th className="py-3 px-4 font-semibold text-right">Thao tác</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-border/60">
                        {candidates.map((candidate) => (
                          <tr key={candidate.userId} className="hover:bg-background/60 transition-colors">
                            <td className="py-3.5 px-4">
                              <span className="font-semibold text-foreground">{candidate.candidateName}</span>
                            </td>
                            <td className="py-3.5 px-4">
                              <span className="font-mono text-xs text-muted bg-slate-100 px-2 py-0.5 rounded border border-border">
                                {candidate.applicationId}
                              </span>
                            </td>
                            <td className="py-3.5 px-4">
                              <div className="relative w-full max-w-[280px]">
                                <select
                                  className="w-full appearance-none bg-surface border border-input rounded-lg p-2 pr-8 text-xs text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20 focus:border-primary transition-all cursor-pointer"
                                  value={selections[`${demand.jobId}:${candidate.userId}`] || ""}
                                  onChange={(e) =>
                                    setSelections((prev) => ({
                                      ...prev,
                                      [`${demand.jobId}:${candidate.userId}`]: e.target.value,
                                    }))
                                  }
                                >
                                  <option value="">-- Chọn đợt thực tập --</option>
                                  {demand.preferredBatch && (
                                    <option value={demand.preferredBatch}>
                                      {demand.preferredBatch} (Khuyến nghị)
                                    </option>
                                  )}
                                  {batches
                                    .filter((b) => b.batchId !== demand.preferredBatch)
                                    .map((b) => (
                                      <option key={b.batchId} value={b.batchId}>
                                        {b.batchId} ({b.name})
                                      </option>
                                    ))}
                                </select>
                                <ChevronDown className="absolute right-2.5 top-2.5 w-3.5 h-3.5 text-muted pointer-events-none" />
                              </div>
                            </td>
                            <td className="py-3.5 px-4 text-right">
                              <button
                                onClick={() => handlePlace(candidate.userId, demand.jobId, candidate.candidateName)}
                                disabled={assignMutation.isPending}
                                className="px-4 py-1.5 bg-primary text-white rounded-lg text-xs font-medium hover:bg-primary-hover transition-colors shadow-2xs disabled:opacity-50 inline-flex items-center gap-1.5"
                              >
                                {assignMutation.isPending ? (
                                  <Clock className="w-3.5 h-3.5 animate-spin" />
                                ) : (
                                  <Layers className="w-3.5 h-3.5" />
                                )}
                                Ghép đợt
                              </button>
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                  {(demand.placedCandidates?.length ?? 0) > 0 && (
                    <div className="border-t border-border px-4 py-3 bg-background/60 space-y-2">
                      <p className="text-xs font-semibold text-muted uppercase tracking-wider">
                        Đã ghép đợt ({demand.placedCandidates?.length})
                      </p>
                      <div className="space-y-1.5">
                        {demand.placedCandidates?.map((p) => (
                          <div key={p.placementId} className="flex items-center justify-between text-xs bg-surface border border-border rounded-lg px-3 py-2">
                            <div>
                              <span className="font-semibold text-foreground">{p.candidateName}</span>
                              <span className="mx-2 text-muted">•</span>
                              <span className="font-mono text-primary">{p.batchId}</span>
                            </div>
                            <button
                              type="button"
                              onClick={() => cancelMutation.mutate(p.placementId)}
                              disabled={cancelMutation.isPending}
                              className="text-danger hover:underline font-medium disabled:opacity-50"
                            >
                              Hủy ghép
                            </button>
                          </div>
                        ))}
                      </div>
                    </div>
                  )}
                </CardContent>
              </Card>
            );
          })}
        </div>
      )}

      {/* Lịch sử phê duyệt & ghép đợt */}
      <Card className="shadow-2xs border-border overflow-hidden bg-surface">
        <CardHeader className="bg-background/60 border-b border-border py-4 px-5 space-y-3">
          <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2">
            <CardTitle className="text-base font-semibold text-foreground flex items-center gap-2">
              <History className="w-4 h-4 text-primary" />
              Lịch sử phê duyệt &amp; ghép đợt ({historyItems.length}/{rawHistoryItems.length})
            </CardTitle>
          </div>
          <div className="flex flex-col md:flex-row gap-2">
            <div className="relative flex-1">
              <Search className="absolute left-3 top-1/2 -translate-y-1/2 h-3.5 w-3.5 text-muted pointer-events-none" />
              <input
                type="text"
                value={historySearch}
                onChange={(e) => setHistorySearch(e.target.value)}
                placeholder="Tìm ứng viên, vị trí, công ty, đợt IOC..."
                className="w-full pl-8 pr-3 py-1.5 text-xs rounded-lg border border-border bg-surface text-foreground placeholder:text-muted outline-none focus:border-primary"
              />
            </div>
            <select
              aria-label="Lọc theo đợt IOC"
              value={historyBatchFilter}
              onChange={(e) => setHistoryBatchFilter(e.target.value)}
              className="rounded-lg border border-border bg-surface px-2.5 py-1.5 text-xs text-foreground outline-none focus:border-primary"
            >
              <option value="">Tất cả đợt IOC</option>
              {batches.map((b) => (
                <option key={b.batchId} value={b.batchId}>
                  {b.batchId}
                </option>
              ))}
            </select>
            <select
              aria-label="Lọc trạng thái ghép đợt"
              value={historyStatusFilter}
              onChange={(e) => setHistoryStatusFilter(e.target.value as typeof historyStatusFilter)}
              className="rounded-lg border border-border bg-surface px-2.5 py-1.5 text-xs text-foreground outline-none focus:border-primary"
            >
              <option value="ALL">Tất cả trạng thái</option>
              <option value="ACTIVE">Đang thực tập</option>
              <option value="COMPLETED">Hoàn thành</option>
              <option value="CANCELLED">Đã hủy</option>
            </select>
            <select
              aria-label="Sắp xếp lịch sử ghép đợt"
              value={historySort}
              onChange={(e) => setHistorySort(e.target.value as typeof historySort)}
              className="rounded-lg border border-border bg-surface px-2.5 py-1.5 text-xs text-foreground outline-none focus:border-primary"
            >
              <option value="newest">Mới nhất</option>
              <option value="oldest">Cũ nhất</option>
              <option value="name_asc">Tên ứng viên A → Z</option>
            </select>
          </div>
        </CardHeader>
        <CardContent className="p-0">
          {isHistoryLoading ? (
            <div className="p-5 space-y-2">
              <Skeleton className="h-10 w-full" />
              <Skeleton className="h-10 w-full" />
            </div>
          ) : historyItems.length === 0 ? (
            <div className="p-8 text-center text-sm text-muted">
              Chưa có lịch sử ghép hoặc hủy đợt thực tập nào.
            </div>
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-sm text-left">
                <thead className="bg-background/60 border-b border-border text-xs text-muted uppercase tracking-wider">
                  <tr>
                    <th className="py-3 px-4 font-semibold">Ứng viên</th>
                    <th className="py-3 px-4 font-semibold">Vị trí / Doanh nghiệp</th>
                    <th className="py-3 px-4 font-semibold">Đợt IOC</th>
                    <th className="py-3 px-4 font-semibold">Người phê duyệt</th>
                    <th className="py-3 px-4 font-semibold">Thời gian</th>
                    <th className="py-3 px-4 font-semibold">Trạng thái</th>
                    <th className="py-3 px-4 font-semibold text-right">Thao tác</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-border/60">
                  {historyItems.map((item) => {
                    const isCancelled = item.status === "CANCELLED";
                    const isCompleted = item.status === "COMPLETED";
                    const isPrivateEnroll = item.source === "PRIVATE_JD_ENROLL";
                    const actionTime = isCancelled && item.cancelledAt ? item.cancelledAt : item.placedAt;
                    const actorName = isCancelled && item.cancelledByName ? item.cancelledByName : item.placedByName;
                    return (
                      <tr key={item.id} className="hover:bg-background/60 transition-colors">
                        <td className="py-3 px-4">
                          <div className="font-semibold text-foreground">{item.candidateName}</div>
                          {item.candidateEmail && (
                            <div className="text-xs text-muted">{item.candidateEmail}</div>
                          )}
                        </td>
                        <td className="py-3 px-4">
                          <div className="font-medium text-foreground">{item.jobTitle}</div>
                          <div className="text-xs text-muted">{item.companyName}</div>
                        </td>
                        <td className="py-3 px-4">
                          <span className="font-mono text-xs bg-slate-100 px-2 py-0.5 rounded border border-border">
                            {item.batchId}
                          </span>
                        </td>
                        <td className="py-3 px-4 text-xs text-foreground">
                          {actorName || "Cán bộ"}
                        </td>
                        <td className="py-3 px-4 text-xs text-muted">
                          {actionTime ? new Date(actionTime).toLocaleString("vi-VN") : "—"}
                        </td>
                        <td className="py-3 px-4">
                          {isCancelled ? (
                            <Badge variant="outline" className="bg-red-50 text-red-700 border-red-200 gap-1 text-xs">
                              <XCircle className="w-3 h-3" /> Đã hủy
                            </Badge>
                          ) : isCompleted ? (
                            <Badge variant="outline" className="bg-sky-50 text-sky-700 border-sky-200 gap-1 text-xs">
                              <CheckCircle2 className="w-3 h-3" /> Đã hoàn thành
                            </Badge>
                          ) : (
                            <Badge variant="outline" className="bg-emerald-50 text-emerald-700 border-emerald-200 gap-1 text-xs">
                              <CheckCircle2 className="w-3 h-3" /> Đã ghép
                            </Badge>
                          )}
                        </td>
                        <td className="py-3 px-4 text-right">
                          {!isCancelled && !isCompleted ? (
                            <div className="inline-flex items-center gap-3">
                              <button
                                type="button"
                                onClick={() => completeMutation.mutate(item.id)}
                                disabled={completeMutation.isPending || cancelMutation.isPending}
                                className="text-xs text-primary hover:underline font-medium disabled:opacity-50"
                              >
                                Hoàn thành
                              </button>
                              {!isPrivateEnroll && (
                                <button
                                  type="button"
                                  onClick={() => cancelMutation.mutate(item.id)}
                                  disabled={cancelMutation.isPending || completeMutation.isPending}
                                  className="text-xs text-danger hover:underline font-medium disabled:opacity-50"
                                >
                                  Hủy ghép
                                </button>
                              )}
                            </div>
                          ) : (
                            <span className="text-xs text-muted">—</span>
                          )}
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          )}
        </CardContent>
      </Card>
      {/* Create/Edit IOC Batch Modal */}
      <Modal
        isOpen={isBatchModalOpen}
        onClose={() => setIsBatchModalOpen(false)}
        title={editingBatch ? `Chỉnh sửa đợt thực tập (${editingBatch.batchCode || editingBatch.batchId})` : "Tạo Đợt thực tập IOC mới"}
        size="md"
      >
        <div className="space-y-4">
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <div className="space-y-1">
              <label className="block text-xs font-semibold text-foreground">
                Mã đợt thực tập <span className="text-danger">*</span>
              </label>
              <input
                type="text"
                value={batchCode}
                disabled={Boolean(editingBatch)}
                onChange={(e) => setBatchCode(e.target.value.toUpperCase())}
                placeholder="VD: IOC-2027-S1"
                className="w-full h-9 px-3 text-sm rounded-lg border border-border bg-surface disabled:bg-slate-100 font-mono"
              />
            </div>
            <div className="space-y-1">
              <label className="block text-xs font-semibold text-foreground">Trạng thái</label>
              <select
                value={batchStatus}
                onChange={(e) => setBatchStatus(e.target.value as "OPEN" | "IN_PROGRESS" | "CLOSED")}
                className="w-full h-9 px-3 text-sm rounded-lg border border-border bg-surface"
              >
                <option value="OPEN">Đang mở đăng ký (OPEN)</option>
                <option value="IN_PROGRESS">Đang diễn ra (IN_PROGRESS)</option>
                <option value="CLOSED">Đã đóng (CLOSED)</option>
              </select>
            </div>
          </div>

          <div className="space-y-1">
            <label className="block text-xs font-semibold text-foreground">
              Tên đợt thực tập <span className="text-danger">*</span>
            </label>
            <input
              type="text"
              value={batchName}
              onChange={(e) => setBatchName(e.target.value)}
              placeholder="VD: Đợt thực tập IOC Mùa Xuân 2027"
              className="w-full h-9 px-3 text-sm rounded-lg border border-border bg-surface"
            />
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <div className="space-y-1">
              <label className="block text-xs font-semibold text-foreground">
                Ngày bắt đầu <span className="text-danger">*</span>
              </label>
              <input
                type="date"
                value={batchStartDate}
                onChange={(e) => setBatchStartDate(e.target.value)}
                className="w-full h-9 px-3 text-sm rounded-lg border border-border bg-surface"
              />
            </div>
            <div className="space-y-1">
              <label className="block text-xs font-semibold text-foreground">
                Ngày kết thúc <span className="text-danger">*</span>
              </label>
              <input
                type="date"
                value={batchEndDate}
                min={batchStartDate || undefined}
                onChange={(e) => setBatchEndDate(e.target.value)}
                className="w-full h-9 px-3 text-sm rounded-lg border border-border bg-surface"
              />
            </div>
          </div>

          <div className="rounded-xl border border-indigo-200 bg-indigo-50/70 px-3.5 py-2.5 text-xs flex items-center justify-between">
            <span className="text-indigo-900 font-medium">Thời lượng quy đổi tự động cho Mentor & HR:</span>
            <span className="font-bold text-indigo-700 text-sm">
              {previewWeeks != null ? `${previewWeeks} tuần` : "Chọn đủ 2 ngày để tính"}
            </span>
          </div>

          <div className="space-y-1">
            <label className="block text-xs font-semibold text-foreground">Mô tả / Ghi chú đợt</label>
            <textarea
              rows={2}
              value={batchDescription}
              onChange={(e) => setBatchDescription(e.target.value)}
              placeholder="Thông tin phạm vi, đối tượng học viên hoặc lịch nghiệm thu dự kiến..."
              className="w-full px-3 py-2 text-sm rounded-lg border border-border bg-surface"
            />
          </div>

          <div className="flex justify-end gap-2 pt-2 border-t border-border">
            <Button variant="ghost" size="sm" onClick={() => setIsBatchModalOpen(false)}>
              Hủy
            </Button>
            <Button
              variant="primary"
              size="sm"
              isLoading={saveBatchMutation.isPending}
              onClick={() => saveBatchMutation.mutate()}
            >
              {editingBatch ? "Lưu cập nhật" : "Tạo đợt thực tập"}
            </Button>
          </div>
        </div>
      </Modal>
    </div>
  );
}
