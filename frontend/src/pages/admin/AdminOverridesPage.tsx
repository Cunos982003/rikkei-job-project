import React, { useState } from "react";
import { Link } from "react-router-dom";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  AlertOctagon,
  CheckCircle2,
  XCircle,
  RefreshCw,
  ShieldAlert,
  ChevronLeft,
  ChevronRight,
  ExternalLink,
} from "lucide-react";
import { toast } from "sonner";
import {
  evidenceApi,
  type EvidenceReportItem,
  type ViolationReportItem,
} from "../../api/endpoints/evidence.api";
import { Card, CardContent } from "../../components/common/Card";
import { Button } from "../../components/common/Button";
import { Badge } from "../../components/common/Badge";
import { Modal } from "../../components/common/Modal";

type ActiveTab = "evidence" | "violations";

const STATUS_BADGE: Record<string, "warning" | "verified" | "danger" | "default"> = {
  OPEN: "warning",
  RESOLVED: "verified",
  REJECTED: "danger",
  DISMISSED: "default",
};

const STATUS_LABEL: Record<string, string> = {
  OPEN: "Chờ xử lý",
  RESOLVED: "Đã xử lý",
  REJECTED: "Đã từ chối",
  DISMISSED: "Đã bỏ qua",
};

function formatDateTime(iso?: string | null): string {
  if (!iso) return "—";
  try {
    return new Date(iso).toLocaleString("vi-VN");
  } catch {
    return iso;
  }
}

export const AdminOverridesPage: React.FC = () => {
  const queryClient = useQueryClient();
  const [tab, setTab] = useState<ActiveTab>("evidence");
  const [statusFilter, setStatusFilter] = useState<string>("OPEN");
  const [page, setPage] = useState<number>(0);

  const [actionModal, setActionModal] = useState<{
    kind: "evidence" | "violation";
    mode: "resolve" | "reject";
    item: EvidenceReportItem | ViolationReportItem;
  } | null>(null);
  const [reasonNote, setReasonNote] = useState<string>("");
  const [confirmedOverrideCheck, setConfirmedOverrideCheck] = useState<boolean>(false);
  const [closeViolatingTarget, setCloseViolatingTarget] = useState<boolean>(true);

  const evidenceQuery = useQuery({
    queryKey: ["admin-evidence-reports", statusFilter, page],
    queryFn: () => evidenceApi.getEvidenceReports({ status: statusFilter, page, size: 15 }),
    enabled: tab === "evidence",
  });

  const violationQuery = useQuery({
    queryKey: ["admin-violation-reports", statusFilter, page],
    queryFn: () => evidenceApi.getViolationReports({ status: statusFilter, page, size: 15 }),
    enabled: tab === "violations",
  });

  const handleMutation = useMutation({
    mutationFn: async () => {
      if (!actionModal) return;
      const note = reasonNote.trim();
      if (!note) throw new Error("Vui lòng nhập lý do xử lý");
      if (actionModal.kind === "evidence") {
        if (actionModal.mode === "resolve" && !confirmedOverrideCheck) {
          throw new Error("Vui lòng xác nhận đã kiểm tra / sửa dữ liệu nguồn ngoài trước khi phê duyệt");
        }
        return actionModal.mode === "resolve"
          ? evidenceApi.resolveEvidenceReport(actionModal.item.id, note)
          : evidenceApi.rejectEvidenceReport(actionModal.item.id, note);
      }
      return actionModal.mode === "resolve"
        ? evidenceApi.resolveViolationReport(actionModal.item.id, note, closeViolatingTarget)
        : evidenceApi.dismissViolationReport(actionModal.item.id, note);
    },
    onSuccess: () => {
      toast.success("Đã cập nhật trạng thái xử lý và ghi nhận Audit Log");
      setActionModal(null);
      setReasonNote("");
      setConfirmedOverrideCheck(false);
      void queryClient.invalidateQueries({ queryKey: ["admin-evidence-reports"] });
      void queryClient.invalidateQueries({ queryKey: ["admin-violation-reports"] });
    },
    onError: (err: unknown) => {
      const message = err instanceof Error ? err.message : "Không thể xử lý yêu cầu lúc này";
      toast.error(message);
    },
  });

  const activeQuery = tab === "evidence" ? evidenceQuery : violationQuery;
  const pageData = activeQuery.data?.data;
  const pagination = pageData?.pagination;

  const statusOptions =
    tab === "evidence"
      ? [
          { value: "OPEN", label: "Chờ xử lý" },
          { value: "RESOLVED", label: "Đã xử lý" },
          { value: "REJECTED", label: "Đã từ chối" },
          { value: "ALL", label: "Tất cả" },
        ]
      : [
          { value: "OPEN", label: "Chờ xử lý" },
          { value: "RESOLVED", label: "Đã xử lý" },
          { value: "DISMISSED", label: "Đã bỏ qua" },
          { value: "ALL", label: "Tất cả" },
        ];

  return (
    <div className="w-full space-y-6">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between border-b border-border pb-4">
        <div>
          <h1 className="text-2xl font-bold text-foreground flex items-center gap-2.5">
            <AlertOctagon className="h-6 w-6 text-primary" />
            Báo sai bằng chứng & Báo cáo vi phạm
          </h1>
          <p className="mt-1 text-sm text-muted">
            Tiếp nhận, thẩm định khiếu nại bằng chứng điểm số và báo cáo vi phạm từ người dùng.
          </p>
        </div>

        <Button
          variant="outline"
          size="sm"
          leftIcon={<RefreshCw className={`h-4 w-4 ${activeQuery.isFetching ? "animate-spin" : ""}`} />}
          onClick={() => void activeQuery.refetch()}
        >
          Làm mới
        </Button>
      </div>

      {/* Tabs */}
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-border">
        <div className="flex gap-2">
          <button
            type="button"
            onClick={() => {
              setTab("evidence");
              setStatusFilter("OPEN");
              setPage(0);
            }}
            className={
              tab === "evidence"
                ? "border-b-2 border-primary px-4 py-2 text-sm font-semibold text-primary cursor-pointer"
                : "px-4 py-2 text-sm font-medium text-muted hover:text-foreground cursor-pointer"
            }
          >
            <AlertOctagon className="mr-2 inline h-4 w-4" />
            Báo sai bằng chứng
          </button>
          <button
            type="button"
            onClick={() => {
              setTab("violations");
              setStatusFilter("OPEN");
              setPage(0);
            }}
            className={
              tab === "violations"
                ? "border-b-2 border-primary px-4 py-2 text-sm font-semibold text-primary cursor-pointer"
                : "px-4 py-2 text-sm font-medium text-muted hover:text-foreground cursor-pointer"
            }
          >
            <ShieldAlert className="mr-2 inline h-4 w-4" />
            Báo cáo vi phạm & Khiếu nại
          </button>
        </div>

        <div className="flex items-center gap-2 pb-2">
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
                  ? "rounded-lg border border-primary bg-primary px-3 py-1 text-xs font-semibold text-white cursor-pointer"
                  : "rounded-lg border border-border bg-surface px-3 py-1 text-xs font-semibold text-muted hover:text-foreground cursor-pointer"
              }
            >
              {opt.label}
            </button>
          ))}
        </div>
      </div>

      <Card>
        <CardContent className="p-0">
          {activeQuery.isLoading ? (
            <div className="py-12 text-center text-sm text-muted">Đang tải danh sách yêu cầu...</div>
          ) : activeQuery.isError ? (
            <div className="p-6 text-center text-sm text-rose-500">
              Không thể kết nối tới `evidence-service`. Vui lòng thử lại sau.
            </div>
          ) : (pageData?.items?.length ?? 0) === 0 ? (
            <div className="py-12 text-center text-sm text-muted">Không có yêu cầu nào trong trạng thái này.</div>
          ) : tab === "evidence" ? (
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead className="border-b border-border bg-background text-xs font-semibold uppercase text-muted">
                  <tr>
                    <th className="px-4 py-3">Thời gian</th>
                    <th className="px-4 py-3">Evidence / Ứng viên</th>
                    <th className="px-4 py-3">Lý do báo sai</th>
                    <th className="px-4 py-3">Trạng thái</th>
                    <th className="px-4 py-3">Ghi chú xử lý</th>
                    <th className="px-4 py-3 text-right">Thao tác</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-border">
                  {(evidenceQuery.data?.data?.items ?? []).map((item) => (
                    <tr key={item.id} className="hover:bg-background/60">
                      <td className="px-4 py-3 whitespace-nowrap text-xs text-muted">
                        {formatDateTime(item.createdAt)}
                      </td>
                      <td className="px-4 py-3 text-xs">
                        <div className="font-mono text-foreground" title={item.evidenceId}>
                          EV: {item.evidenceId.slice(0, 8)}...
                        </div>
                        <div className="font-mono text-muted" title={item.userId}>
                          User: {item.userId.slice(0, 8)}...
                        </div>
                      </td>
                      <td className="px-4 py-3 text-sm text-foreground max-w-md">{item.reason}</td>
                      <td className="px-4 py-3">
                        <Badge variant={STATUS_BADGE[item.status] ?? "default"}>
                          {STATUS_LABEL[item.status] ?? item.status}
                        </Badge>
                      </td>
                      <td className="px-4 py-3 text-xs text-muted max-w-xs">{item.resolutionNote || "—"}</td>
                      <td className="px-4 py-3 text-right whitespace-nowrap">
                        {item.status === "OPEN" ? (
                          <div className="inline-flex items-center gap-2">
                            <Link
                              to={`/staff/sync?userId=${encodeURIComponent(item.userId)}`}
                              className="inline-flex items-center gap-1 rounded-lg border border-border px-2.5 py-1.5 text-xs font-medium text-foreground hover:border-primary/40 hover:text-primary"
                              title="Mở hồ sơ nguồn ngoài để đối chiếu & sửa tay điểm"
                            >
                              <ExternalLink className="h-3.5 w-3.5" />
                              Sửa nguồn ngoài
                            </Link>
                            <Button
                              variant="primary"
                              size="sm"
                              leftIcon={<CheckCircle2 className="h-3.5 w-3.5" />}
                              onClick={() => {
                                setActionModal({ kind: "evidence", mode: "resolve", item });
                                setReasonNote("");
                                setConfirmedOverrideCheck(false);
                              }}
                            >
                              Phê duyệt
                            </Button>
                            <Button
                              variant="outline"
                              size="sm"
                              leftIcon={<XCircle className="h-3.5 w-3.5" />}
                              onClick={() => {
                                setActionModal({ kind: "evidence", mode: "reject", item });
                                setReasonNote("");
                                setConfirmedOverrideCheck(false);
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
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead className="border-b border-border bg-background text-xs font-semibold uppercase text-muted">
                  <tr>
                    <th className="px-4 py-3">Thời gian</th>
                    <th className="px-4 py-3">Đối tượng</th>
                    <th className="px-4 py-3">Phân loại & Lý do</th>
                    <th className="px-4 py-3">Trạng thái</th>
                    <th className="px-4 py-3">Ghi chú xử lý</th>
                    <th className="px-4 py-3 text-right">Thao tác</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-border">
                  {(violationQuery.data?.data?.items ?? []).map((item) => (
                    <tr key={item.id} className="hover:bg-background/60">
                      <td className="px-4 py-3 whitespace-nowrap text-xs text-muted">
                        {formatDateTime(item.createdAt)}
                      </td>
                      <td className="px-4 py-3 text-xs">
                        <div className="font-semibold text-foreground">{item.targetType}</div>
                        <div className="text-muted truncate max-w-[200px]" title={item.targetLabel || item.targetId}>
                          {item.targetLabel || item.targetId}
                        </div>
                      </td>
                      <td className="px-4 py-3 max-w-md">
                        <div className="text-xs font-semibold text-primary">{item.category}</div>
                        <div className="text-sm text-foreground">{item.reason}</div>
                      </td>
                      <td className="px-4 py-3">
                        <Badge variant={STATUS_BADGE[item.status] ?? "default"}>
                          {STATUS_LABEL[item.status] ?? item.status}
                        </Badge>
                      </td>
                      <td className="px-4 py-3 text-xs text-muted max-w-xs">{item.resolutionNote || "—"}</td>
                      <td className="px-4 py-3 text-right whitespace-nowrap">
                        {item.status === "OPEN" ? (
                          <div className="inline-flex items-center gap-2">
                            {(item.targetType === "COMPANY" || item.targetType === "USER") && (
                              <Link
                                to={item.targetType === "USER" ? "/admin/users" : "/staff/companies"}
                                className="inline-flex items-center gap-1 rounded-lg border border-border px-2.5 py-1.5 text-xs font-medium text-foreground hover:border-primary/40 hover:text-primary"
                              >
                                <ExternalLink className="h-3.5 w-3.5" />
                                {item.targetType === "USER" ? "Quản lý User" : "Quản lý DN"}
                              </Link>
                            )}
                            <Button
                              variant="primary"
                              size="sm"
                              leftIcon={<CheckCircle2 className="h-3.5 w-3.5" />}
                              onClick={() => {
                                setActionModal({ kind: "violation", mode: "resolve", item });
                                setReasonNote("");
                                setCloseViolatingTarget(item.targetType === "JOB_POSTING");
                              }}
                            >
                              Xử lý vi phạm
                            </Button>
                            <Button
                              variant="outline"
                              size="sm"
                              leftIcon={<XCircle className="h-3.5 w-3.5" />}
                              onClick={() => {
                                setActionModal({ kind: "violation", mode: "reject", item });
                                setReasonNote("");
                              }}
                            >
                              Bỏ qua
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
                Trang {pagination.page + 1} / {pagination.totalPages} ({pagination.totalElements} yêu cầu)
              </span>
              <div className="flex items-center gap-2">
                <Button
                  variant="outline"
                  size="sm"
                  disabled={!pagination.hasPrevious}
                  leftIcon={<ChevronLeft className="h-3.5 w-3.5" />}
                  onClick={() => setPage((p) => Math.max(0, p - 1))}
                >
                  Trước
                </Button>
                <Button
                  variant="outline"
                  size="sm"
                  disabled={!pagination.hasNext}
                  rightIcon={<ChevronRight className="h-3.5 w-3.5" />}
                  onClick={() => setPage((p) => p + 1)}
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
            ? "Xác nhận phê duyệt / xử lý"
            : actionModal?.kind === "evidence"
              ? "Từ chối yêu cầu báo sai"
              : "Bỏ qua báo cáo vi phạm"
        }
        size="md"
      >
        <div className="space-y-4">
          <p className="text-xs text-muted">
            Thao tác này sẽ được ghi nhận vào nhật ký kiểm toán bất biến (Audit Log).
          </p>
          {actionModal?.kind === "evidence" && actionModal.mode === "resolve" && (
            <div className="space-y-2.5 rounded-lg border border-amber-500/35 bg-amber-500/10 p-3 text-xs">
              <div className="flex items-center justify-between gap-2">
                <span className="font-semibold text-amber-600">
                  Bước bắt buộc (Cách B): Đối chiếu / sửa điểm trước khi chốt
                </span>
                <Link
                  to={`/staff/sync?userId=${encodeURIComponent((actionModal.item as EvidenceReportItem).userId)}`}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="inline-flex items-center gap-1 font-semibold text-primary hover:underline"
                >
                  <ExternalLink className="h-3.5 w-3.5" />
                  Mở Đồng bộ dữ liệu
                </Link>
              </div>
              <label className="flex items-start gap-2 cursor-pointer text-foreground">
                <input
                  type="checkbox"
                  checked={confirmedOverrideCheck}
                  onChange={(e) => setConfirmedOverrideCheck(e.target.checked)}
                  className="mt-0.5 rounded border-border"
                />
                <span>
                  Tôi xác nhận đã kiểm tra và điều chỉnh dữ liệu nguồn ngoài (nếu cần) tại trang Đồng bộ dữ liệu.
                </span>
              </label>
            </div>
          )}
          {actionModal?.kind === "violation" &&
            actionModal.mode === "resolve" &&
            (actionModal.item as ViolationReportItem).targetType === "JOB_POSTING" && (
              <label className="flex items-center gap-2 rounded-lg border border-rose-500/35 bg-rose-500/10 p-3 text-xs text-foreground cursor-pointer">
                <input
                  type="checkbox"
                  checked={closeViolatingTarget}
                  onChange={(e) => setCloseViolatingTarget(e.target.checked)}
                  className="rounded border-border"
                />
                <span>Đóng tin tuyển dụng vi phạm ngay sau khi xác nhận</span>
              </label>
            )}
          <div>
            <label className="mb-1.5 block text-xs font-semibold text-foreground">
              Lý do / Ghi chú kết luận <span className="text-rose-500">*</span>
            </label>
            <textarea
              rows={4}
              value={reasonNote}
              onChange={(e) => setReasonNote(e.target.value)}
              placeholder="Nhập kết quả kiểm tra, đối chiếu bằng chứng hoặc hướng xử lý..."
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
              disabled={
                !reasonNote.trim() ||
                (actionModal?.kind === "evidence" && actionModal.mode === "resolve" && !confirmedOverrideCheck)
              }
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
