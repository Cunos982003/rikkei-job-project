import React, { useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  AlertOctagon,
  CheckCircle2,
  XCircle,
  RefreshCw,
  Search,
  ChevronLeft,
  ChevronRight,
} from "lucide-react";
import { toast } from "sonner";
import {
  evidenceApi,
  type EvidenceReportItem,
} from "../../api/endpoints/evidence.api";
import { Card, CardContent } from "../../components/common/Card";
import { Button } from "../../components/common/Button";
import { Badge } from "../../components/common/Badge";
import { Modal } from "../../components/common/Modal";
import { shouldToastInCatch } from "@/utils/jobSafety";

const STATUS_BADGE: Record<string, "warning" | "verified" | "danger" | "primary"> = {
  FORWARDED_TO_MENTOR: "primary",
  RESOLVED: "verified",
  REJECTED: "danger",
};

const STATUS_LABEL: Record<string, string> = {
  FORWARDED_TO_MENTOR: "Chờ Mentor kiểm tra",
  RESOLVED: "Đã xử lý",
  REJECTED: "Đã từ chối",
};

function formatDateTime(iso?: string | null): string {
  if (!iso) return "—";
  try {
    return new Date(iso).toLocaleString("vi-VN");
  } catch {
    return iso;
  }
}

export const MentorReportsPage: React.FC = () => {
  const queryClient = useQueryClient();
  const [statusFilter, setStatusFilter] = useState<string>("FORWARDED_TO_MENTOR");
  const [searchQuery, setSearchQuery] = useState<string>("");
  const [sortBy, setSortBy] = useState<"newest" | "oldest">("newest");
  const [page, setPage] = useState<number>(0);

  const [actionModal, setActionModal] = useState<{
    mode: "resolve" | "reject";
    item: EvidenceReportItem;
  } | null>(null);
  const [reasonNote, setReasonNote] = useState<string>("");
  const [updatedScore, setUpdatedScore] = useState<string>("");
  const [updatedTitle, setUpdatedTitle] = useState<string>("");
  const [verifiedAction, setVerifiedAction] = useState<"" | "true" | "false">("");

  const reportsQuery = useQuery({
    queryKey: ["mentor-evidence-reports", statusFilter, page],
    queryFn: () =>
      evidenceApi.getMentorEvidenceReports({
        status: statusFilter,
        page,
        size: 15,
      }),
  });

  const handleMutation = useMutation({
    mutationFn: async () => {
      if (!actionModal) return;
      const note = reasonNote.trim();
      if (!note) throw new Error("Vui lòng nhập ghi chú kết luận");

      if (actionModal.mode === "resolve") {
        const parsedScore = updatedScore.trim() !== "" ? Number(updatedScore) : undefined;
        if (parsedScore !== undefined && (Number.isNaN(parsedScore) || parsedScore < 0 || parsedScore > 100)) {
          throw new Error("Điểm cập nhật phải nằm trong khoảng 0 - 100");
        }
        return evidenceApi.mentorResolveEvidenceReport(actionModal.item.id, note, {
          updatedScore: parsedScore,
          updatedTitle: updatedTitle.trim() ? updatedTitle.trim() : undefined,
          verified: verifiedAction !== "" ? verifiedAction === "true" : undefined,
        });
      }

      return evidenceApi.mentorRejectEvidenceReport(actionModal.item.id, note);
    },
    onSuccess: () => {
      toast.success("Đã xử lý yêu cầu và gửi thông báo tới ứng viên & Admin");
      setActionModal(null);
      setReasonNote("");
      setUpdatedScore("");
      setUpdatedTitle("");
      setVerifiedAction("");
      void queryClient.invalidateQueries({ queryKey: ["mentor-evidence-reports"] });
    },
    onError: (err: unknown) => {
      const msg = err instanceof Error ? err.message : "Không thể xử lý yêu cầu lúc này";
      if (shouldToastInCatch(err)) {
        toast.error(msg);
      }
    },
  });

  const pageData = reportsQuery.data?.data;
  const pagination = pageData?.pagination;
  const items = useMemo(() => {
    const raw = pageData?.items ?? [];
    const q = searchQuery.trim().toLowerCase();
    const list = q
      ? raw.filter((item) =>
          [item.targetLabel, item.reason, item.adminNote, item.resolutionNote, item.evidenceId, item.userId]
            .filter(Boolean)
            .join(" ")
            .toLowerCase()
            .includes(q)
        )
      : [...raw];
    list.sort((a, b) => {
      const ta = new Date(a.forwardedAt || a.createdAt || 0).getTime();
      const tb = new Date(b.forwardedAt || b.createdAt || 0).getTime();
      return sortBy === "oldest" ? ta - tb : tb - ta;
    });
    return list;
  }, [pageData?.items, searchQuery, sortBy]);

  const statusOptions = [
    { value: "FORWARDED_TO_MENTOR", label: "Chờ kiểm tra" },
    { value: "RESOLVED", label: "Đã xử lý" },
    { value: "REJECTED", label: "Đã từ chối" },
    { value: "ALL", label: "Tất cả" },
  ];

  return (
    <div className="w-full space-y-4">
      <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between border-b border-border pb-3">
        <div>
          <h1 className="text-xl font-bold text-foreground flex items-center gap-2">
            <AlertOctagon className="h-5 w-5 text-primary" />
            Khiếu nại bằng chứng được chuyển giao
          </h1>
          <p className="mt-0.5 text-xs text-muted">
            Kiểm tra, đối chiếu và cập nhật lại bằng chứng kỹ năng theo yêu cầu chuyển từ Admin.
          </p>
        </div>

        <Button
          variant="outline"
          size="sm"
          leftIcon={<RefreshCw className={`h-4 w-4 ${reportsQuery.isFetching ? "animate-spin" : ""}`} />}
          onClick={() => void reportsQuery.refetch()}
        >
          Làm mới
        </Button>
      </div>

      <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-2.5">
        <div className="flex flex-wrap items-center gap-2">
          {statusOptions.map((opt) => (
            <button
              key={opt.value}
              type="button"
              onClick={() => {
                setStatusFilter(opt.value);
                setPage(0);
              }}
              className={
                statusFilter === opt.value
                  ? "rounded-lg border border-primary bg-primary px-3 py-1.5 text-xs font-semibold text-white cursor-pointer"
                  : "rounded-lg border border-border bg-surface px-3 py-1.5 text-xs font-semibold text-muted hover:text-foreground cursor-pointer"
              }
            >
              {opt.label}
            </button>
          ))}
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <div className="relative flex-1 sm:w-60">
            <Search className="h-3.5 w-3.5 text-muted absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
            <input
              type="text"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Tìm bằng chứng, lý do, ghi chú..."
              className="w-full pl-8 pr-3 py-1.5 text-xs rounded-lg border border-border bg-surface text-foreground placeholder:text-muted outline-none focus:border-primary"
            />
          </div>
          <select
            aria-label="Sắp xếp khiếu nại bằng chứng"
            value={sortBy}
            onChange={(e) => setSortBy(e.target.value as typeof sortBy)}
            className="rounded-lg border border-border bg-surface px-2.5 py-1.5 text-xs text-foreground outline-none focus:border-primary"
          >
            <option value="newest">Mới nhất</option>
            <option value="oldest">Cũ nhất</option>
          </select>
        </div>
      </div>

      <Card>
        <CardContent className="p-0">
          {reportsQuery.isLoading ? (
            <div className="py-12 text-center text-sm text-muted">Đang tải danh sách yêu cầu...</div>
          ) : reportsQuery.isError ? (
            <div className="p-6 text-center text-sm text-rose-500">
              Không thể tải danh sách khiếu nại được giao.
            </div>
          ) : items.length === 0 ? (
            <div className="py-12 text-center text-sm text-muted">
              Không có yêu cầu nào ở trạng thái hiện tại.
            </div>
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead className="border-b border-border bg-background text-xs uppercase text-muted">
                  <tr>
                    <th className="px-4 py-3">Thời gian</th>
                    <th className="px-4 py-3">Bằng chứng / Ứng viên</th>
                    <th className="px-4 py-3">Lý do ứng viên báo sai</th>
                    <th className="px-4 py-3">Ghi chú từ Admin</th>
                    <th className="px-4 py-3">Trạng thái</th>
                    <th className="px-4 py-3 text-right">Thao tác</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-border">
                  {items.map((item) => (
                    <tr key={item.id} className="hover:bg-background/60">
                      <td className="px-4 py-3 whitespace-nowrap text-xs text-muted">
                        {formatDateTime(item.forwardedAt || item.createdAt)}
                      </td>
                      <td className="px-4 py-3 text-xs">
                        {item.targetLabel && (
                          <div className="font-semibold text-foreground">{item.targetLabel}</div>
                        )}
                        <div className="font-mono text-muted" title={item.evidenceId}>
                          Evidence: {item.evidenceId.slice(0, 8)}...
                        </div>
                        <div className="font-mono text-muted" title={item.userId}>
                          User: {item.userId.slice(0, 8)}...
                        </div>
                      </td>
                      <td className="px-4 py-3 text-xs text-foreground max-w-xs">{item.reason}</td>
                      <td className="px-4 py-3 text-xs text-muted max-w-xs">
                        {item.adminNote || item.resolutionNote || "—"}
                      </td>
                      <td className="px-4 py-3">
                        <Badge variant={STATUS_BADGE[item.status] ?? "primary"}>
                          {STATUS_LABEL[item.status] ?? item.status}
                        </Badge>
                      </td>
                      <td className="px-4 py-3 text-right whitespace-nowrap">
                        {item.status === "FORWARDED_TO_MENTOR" ? (
                          <div className="inline-flex items-center gap-2">
                            <Button
                              variant="primary"
                              size="sm"
                              leftIcon={<CheckCircle2 className="h-3.5 w-3.5" />}
                              onClick={() => {
                                setActionModal({ mode: "resolve", item });
                                setReasonNote("");
                                setUpdatedScore("");
                                setUpdatedTitle("");
                                setVerifiedAction("");
                              }}
                            >
                              Xử lý & Cập nhật
                            </Button>
                            <Button
                              variant="outline"
                              size="sm"
                              leftIcon={<XCircle className="h-3.5 w-3.5" />}
                              onClick={() => {
                                setActionModal({ mode: "reject", item });
                                setReasonNote("");
                                setUpdatedScore("");
                                setUpdatedTitle("");
                                setVerifiedAction("");
                              }}
                            >
                              Từ chối
                            </Button>
                          </div>
                        ) : (
                          <span className="text-xs text-muted">{formatDateTime(item.resolvedAt)}</span>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}

          {pagination && pagination.totalPages > 1 && (
            <div className="flex items-center justify-between border-t border-border px-4 py-3 text-xs text-muted">
              <span>
                Trang {pagination.page + 1} / {pagination.totalPages} ({pagination.totalElements} mục)
              </span>
              <div className="flex items-center gap-2">
                <Button
                  size="sm"
                  variant="outline"
                  disabled={pagination.page <= 0}
                  onClick={() => setPage((p) => Math.max(0, p - 1))}
                  leftIcon={<ChevronLeft className="h-3.5 w-3.5" />}
                >
                  Trước
                </Button>
                <Button
                  size="sm"
                  variant="outline"
                  disabled={pagination.page + 1 >= pagination.totalPages}
                  onClick={() => setPage((p) => p + 1)}
                  rightIcon={<ChevronRight className="h-3.5 w-3.5" />}
                >
                  Sau
                </Button>
              </div>
            </div>
          )}
        </CardContent>
      </Card>

      <Modal
        isOpen={Boolean(actionModal)}
        onClose={() => setActionModal(null)}
        title={
          actionModal?.mode === "resolve"
            ? "Xác nhận xử lý & cập nhật bằng chứng"
            : "Từ chối yêu cầu báo sai"
        }
        size="md"
      >
        <div className="space-y-4">
          {actionModal?.item.adminNote && (
            <div className="rounded-lg border border-border bg-background p-3 text-xs text-foreground">
              <span className="font-semibold">Ghi chú từ Admin: </span>
              {actionModal.item.adminNote}
            </div>
          )}

          {actionModal?.mode === "resolve" && (
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5 rounded-lg border border-amber-500/35 bg-amber-500/10 p-3 text-xs">
              <div>
                <label className="mb-1 block font-medium text-foreground">Điểm mới (0–100, tuỳ chọn)</label>
                <input
                  type="number"
                  min={0}
                  max={100}
                  value={updatedScore}
                  onChange={(e) => setUpdatedScore(e.target.value)}
                  placeholder="Giữ nguyên"
                  className="w-full rounded-lg border border-border bg-background px-2.5 py-1.5 text-xs text-foreground"
                />
              </div>
              <div>
                <label className="mb-1 block font-medium text-foreground">Trạng thái xác thực</label>
                <select
                  value={verifiedAction}
                  onChange={(e) => setVerifiedAction(e.target.value as "" | "true" | "false")}
                  className="w-full rounded-lg border border-border bg-background px-2.5 py-1.5 text-xs text-foreground"
                >
                  <option value="">Giữ nguyên</option>
                  <option value="true">Xác thực (verified = true)</option>
                  <option value="false">Thu hồi xác thực (verified = false)</option>
                </select>
              </div>
              <div className="sm:col-span-2">
                <label className="mb-1 block font-medium text-foreground">Tiêu đề mới (tuỳ chọn)</label>
                <input
                  type="text"
                  value={updatedTitle}
                  onChange={(e) => setUpdatedTitle(e.target.value)}
                  placeholder="Giữ nguyên tiêu đề bằng chứng"
                  className="w-full rounded-lg border border-border bg-background px-2.5 py-1.5 text-xs text-foreground"
                />
              </div>
            </div>
          )}

          <div>
            <label className="mb-1.5 block text-xs font-semibold text-foreground">
              Kết luận xử lý của Mentor <span className="text-rose-500">*</span>
            </label>
            <textarea
              rows={4}
              value={reasonNote}
              onChange={(e) => setReasonNote(e.target.value)}
              placeholder="Nhập kết quả kiểm tra, đối chiếu và phản hồi gửi ứng viên & Admin..."
              className="w-full rounded-lg border border-border bg-background p-3 text-sm text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20"
            />
          </div>

          <div className="flex justify-end gap-2">
            <Button variant="outline" onClick={() => setActionModal(null)}>
              Hủy
            </Button>
            <Button
              variant={actionModal?.mode === "resolve" ? "primary" : "danger"}
              isLoading={handleMutation.isPending}
              disabled={!reasonNote.trim()}
              onClick={() => handleMutation.mutate()}
            >
              Xác nhận
            </Button>
          </div>
        </div>
      </Modal>
    </div>
  );
};
