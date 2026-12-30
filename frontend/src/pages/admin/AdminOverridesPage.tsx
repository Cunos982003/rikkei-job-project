import React, { useMemo, useState } from "react";
import axios from "axios";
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
  Search,
  Send,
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
import { shouldToastInCatch } from "@/utils/jobSafety";

type ActiveTab = "evidence" | "violations";

const STATUS_BADGE: Record<string, "warning" | "verified" | "danger" | "default" | "primary"> = {
  OPEN: "warning",
  FORWARDED_TO_MENTOR: "primary",
  RESOLVED: "verified",
  REJECTED: "danger",
  DISMISSED: "default",
};

const STATUS_LABEL: Record<string, string> = {
  OPEN: "Chờ xử lý",
  FORWARDED_TO_MENTOR: "Đã chuyển Mentor",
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
  const [searchQuery, setSearchQuery] = useState<string>("");
  const [sortBy, setSortBy] = useState<"newest" | "oldest">("newest");
  const [page, setPage] = useState<number>(0);

  const [actionModal, setActionModal] = useState<{
    kind: "evidence" | "violation";
    mode: "resolve" | "reject" | "forward";
    item: EvidenceReportItem | ViolationReportItem;
  } | null>(null);
  const [reasonNote, setReasonNote] = useState<string>("");
  const [selectedMentorId, setSelectedMentorId] = useState<string>("");
  const [mentorEmailInput, setMentorEmailInput] = useState<string>("");
  const [confirmedOverrideCheck, setConfirmedOverrideCheck] = useState<boolean>(false);
  const [closeViolatingTarget, setCloseViolatingTarget] = useState<boolean>(true);
  const [updatedScore, setUpdatedScore] = useState<string>("");
  const [updatedTitle, setUpdatedTitle] = useState<string>("");
  const [verifiedAction, setVerifiedAction] = useState<"" | "true" | "false">("");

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

  const mentorsQuery = useQuery({
    queryKey: ["admin-evidence-mentors"],
    queryFn: () => evidenceApi.getAvailableMentors(),
    enabled: tab === "evidence",
  });

  const handleMutation = useMutation({
    mutationFn: async () => {
      if (!actionModal) return;
      const note = reasonNote.trim();
      if (!note) throw new Error("Vui lòng nhập lý do xử lý");
      if (actionModal.kind === "evidence") {
        const evItem = actionModal.item as EvidenceReportItem;
        if (actionModal.mode === "forward") {
          return evidenceApi.forwardEvidenceReport(evItem.id, {
            mentorId: selectedMentorId || undefined,
            mentorEmail: !selectedMentorId && mentorEmailInput.trim() ? mentorEmailInput.trim() : undefined,
            adminNote: note,
          });
        }
        const parsedScore = updatedScore.trim() !== "" ? Number(updatedScore) : undefined;
        if (parsedScore !== undefined && (Number.isNaN(parsedScore) || parsedScore < 0 || parsedScore > 100)) {
          throw new Error("Điểm cập nhật phải nằm trong khoảng 0 - 100");
        }
        const hasAutoProfileUpdate =
          parsedScore !== undefined || updatedTitle.trim() !== "" || verifiedAction !== "";
        if (actionModal.mode === "resolve" && !confirmedOverrideCheck && !hasAutoProfileUpdate) {
          throw new Error("Vui lòng chọn cập nhật tự động (Mức 2) hoặc xác nhận đã kiểm tra dữ liệu nguồn");
        }
        return actionModal.mode === "resolve"
          ? evidenceApi.resolveEvidenceReport(evItem.id, note, {
              updatedScore: parsedScore,
              updatedTitle: updatedTitle.trim() ? updatedTitle.trim() : undefined,
              verified: verifiedAction !== "" ? verifiedAction === "true" : undefined,
            })
          : evidenceApi.rejectEvidenceReport(evItem.id, note);
      }
      return actionModal.mode === "resolve"
        ? evidenceApi.resolveViolationReport(actionModal.item.id, note, closeViolatingTarget)
        : evidenceApi.dismissViolationReport(actionModal.item.id, note);
    },
    onSuccess: () => {
      toast.success("Đã cập nhật trạng thái xử lý và ghi nhận Audit Log");
      setActionModal(null);
      setReasonNote("");
      setSelectedMentorId("");
      setMentorEmailInput("");
      setConfirmedOverrideCheck(false);
      setUpdatedScore("");
      setUpdatedTitle("");
      setVerifiedAction("");
      void queryClient.invalidateQueries({ queryKey: ["admin-evidence-reports"] });
      void queryClient.invalidateQueries({ queryKey: ["admin-violation-reports"] });
    },
    onError: (err: unknown) => {
      if (axios.isAxiosError(err)) {
        return;
      }
      const message = err instanceof Error ? err.message : "Không thể xử lý yêu cầu lúc này";
      if (shouldToastInCatch(err)) {
        toast.error(message);
      }
    },
  });

  const activeQuery = tab === "evidence" ? evidenceQuery : violationQuery;
  const pageData = activeQuery.data?.data;
  const pagination = pageData?.pagination;

  const filteredItems = useMemo(() => {
    const raw = (pageData?.items ?? []) as Array<EvidenceReportItem | ViolationReportItem>;
    const q = searchQuery.trim().toLowerCase();
    const list = q
      ? raw.filter((item) => JSON.stringify(item).toLowerCase().includes(q))
      : [...raw];
    list.sort((a, b) => {
      const ta = new Date(a.createdAt || 0).getTime();
      const tb = new Date(b.createdAt || 0).getTime();
      return sortBy === "oldest" ? ta - tb : tb - ta;
    });
    return list;
  }, [pageData?.items, searchQuery, sortBy]);

  const statusOptions =
    tab === "evidence"
      ? [
          { value: "OPEN", label: "Chờ xử lý" },
          { value: "FORWARDED_TO_MENTOR", label: "Đã chuyển Mentor" },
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
    <div className="w-full space-y-4">
      <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between border-b border-border pb-3">
        <div>
          <h1 className="text-xl font-bold text-foreground flex items-center gap-2">
            <AlertOctagon className="h-5 w-5 text-primary" />
            Báo sai bằng chứng & Báo cáo vi phạm
          </h1>
          <p className="mt-0.5 text-xs text-muted">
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

      <div className="flex flex-col sm:flex-row gap-2.5">
        <div className="relative flex-1">
          <Search className="h-4 w-4 text-muted absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
          <input
            type="text"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            placeholder="Tìm theo lý do, mô tả, ID người báo cáo hoặc đối tượng..."
            className="w-full pl-9 pr-3 py-2 text-xs rounded-lg border border-border bg-surface text-foreground placeholder:text-muted outline-none focus:border-primary"
          />
        </div>
        <select
          aria-label="Sắp xếp báo cáo"
          value={sortBy}
          onChange={(e) => setSortBy(e.target.value as typeof sortBy)}
          className="rounded-lg border border-border bg-surface px-3 py-2 text-xs text-foreground outline-none focus:border-primary sm:w-44"
        >
          <option value="newest">Mới nhất</option>
          <option value="oldest">Cũ nhất</option>
        </select>
      </div>

      <Card>
        <CardContent className="p-0">
          {activeQuery.isLoading ? (
            <div className="py-12 text-center text-sm text-muted">Đang tải danh sách yêu cầu...</div>
          ) : activeQuery.isError ? (
            <div className="p-6 text-center text-sm text-rose-500">
              Không thể kết nối tới `evidence-service`. Vui lòng thử lại sau.
            </div>
          ) : filteredItems.length === 0 ? (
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
                  {(filteredItems as EvidenceReportItem[]).map((item) => (
                    <tr key={item.id} className="hover:bg-background/60">
                      <td className="px-4 py-3 whitespace-nowrap text-xs text-muted">
                        {formatDateTime(item.createdAt)}
                      </td>
                      <td className="px-4 py-3 text-xs">
                        <div className="mb-1">
                          <Badge variant="default">Bằng chứng kỹ năng</Badge>
                        </div>
                        {item.targetLabel && (
                          <div className="font-medium text-foreground truncate max-w-[220px]" title={item.targetLabel}>
                            {item.targetLabel}
                          </div>
                        )}
                        <div className="font-mono text-muted" title={item.evidenceId}>
                          ID: {item.evidenceId.slice(0, 8)}...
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
                      <td className="px-4 py-3 text-xs text-muted max-w-xs">
                        {item.resolutionNote || (item.adminNote ? `Admin: ${item.adminNote}` : "—")}
                        {item.assignedMentorEmail && (
                          <div className="mt-1 text-[11px] text-primary">
                            Mentor: {item.assignedMentorEmail}
                          </div>
                        )}
                      </td>
                      <td className="px-4 py-3 text-right whitespace-nowrap">
                        {item.status === "OPEN" || item.status === "FORWARDED_TO_MENTOR" ? (
                          <div className="inline-flex items-center gap-2">
                            <Link
                              to={`/staff/sync?userId=${encodeURIComponent(item.userId)}`}
                              className="inline-flex items-center gap-1 rounded-lg border border-border px-2.5 py-1.5 text-xs font-medium text-foreground hover:border-primary/40 hover:text-primary"
                              title="Mở hồ sơ nguồn ngoài để đối chiếu & sửa tay điểm"
                            >
                              <ExternalLink className="h-3.5 w-3.5" />
                              Sửa nguồn ngoài
                            </Link>
                            {item.status === "OPEN" && (
                              <Button
                                variant="outline"
                                size="sm"
                                leftIcon={<Send className="h-3.5 w-3.5" />}
                                onClick={() => {
                                  setActionModal({ kind: "evidence", mode: "forward", item });
                                  setReasonNote("");
                                  setSelectedMentorId("");
                                  setMentorEmailInput("");
                                }}
                              >
                                Chuyển Mentor
                              </Button>
                            )}
                            <Button
                              variant="primary"
                              size="sm"
                              leftIcon={<CheckCircle2 className="h-3.5 w-3.5" />}
                              onClick={() => {
                                setActionModal({ kind: "evidence", mode: "resolve", item });
                                setReasonNote("");
                                setConfirmedOverrideCheck(false);
                                setUpdatedScore("");
                                setUpdatedTitle("");
                                setVerifiedAction("");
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
                  {(filteredItems as ViolationReportItem[]).map((item) => (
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
                                setCloseViolatingTarget(
                                  item.targetType === "JOB_POSTING" ||
                                  item.targetType === "COMPANY" ||
                                  item.targetType === "USER"
                                );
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
          actionModal?.mode === "forward"
            ? "Chuyển yêu cầu báo sai cho Mentor"
            : actionModal?.mode === "resolve"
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
          {actionModal?.kind === "evidence" && actionModal.mode === "forward" && (
            <div className="space-y-3 rounded-lg border border-primary/25 bg-primary-light p-3 text-xs">
              <p className="text-foreground">
                Chỉ áp dụng cho bằng chứng do <span className="font-semibold">Mentor chấm</span>; mặc định hệ thống tự chuyển cho Mentor đã chấm đánh giá này. Chỉ chọn bên dưới nếu muốn đổi Mentor khác.
              </p>
              <div>
                <label className="mb-1 block font-medium text-foreground">
                  Mentor phụ trách (tuỳ chọn)
                </label>
                <select
                  value={selectedMentorId}
                  onChange={(e) => setSelectedMentorId(e.target.value)}
                  className="w-full rounded-lg border border-border bg-background px-2.5 py-2 text-xs text-foreground"
                >
                  <option value="">Tự động theo Mentor đã chấm (khuyến nghị)</option>
                  {(mentorsQuery.data?.data ?? []).map((m) => (
                    <option key={m.id} value={m.id}>
                      {m.fullName ? `${m.fullName} (${m.email})` : m.email}
                    </option>
                  ))}
                </select>
              </div>
              {!selectedMentorId && (
                <div>
                  <label className="mb-1 block font-medium text-foreground">
                    Hoặc nhập email Mentor thay thế (tuỳ chọn)
                  </label>
                  <input
                    type="email"
                    value={mentorEmailInput}
                    onChange={(e) => setMentorEmailInput(e.target.value)}
                    placeholder="Để trống để dùng Mentor đã chấm"
                    className="w-full rounded-lg border border-border bg-background px-2.5 py-2 text-xs text-foreground"
                  />
                </div>
              )}
            </div>
          )}
          {actionModal?.kind === "evidence" && actionModal.mode === "resolve" && (() => {
            const evItem = actionModal.item as EvidenceReportItem;
            return (
              <div className="space-y-3 rounded-lg border border-amber-500/35 bg-amber-500/10 p-3 text-xs">
                <div className="flex items-center justify-between gap-2">
                  <span className="font-semibold text-amber-600">
                    Xử lý dữ liệu trên profile-service (Mức 2)
                  </span>
                  <Link
                    to={`/staff/sync?userId=${encodeURIComponent(evItem.userId)}`}
                    target="_blank"
                    rel="noopener noreferrer"
                    className="inline-flex items-center gap-1 font-semibold text-primary hover:underline"
                  >
                    <ExternalLink className="h-3.5 w-3.5" />
                    Mở Đồng bộ dữ liệu
                  </Link>
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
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

                <label className="flex items-start gap-2 cursor-pointer text-foreground pt-1 border-t border-amber-500/20">
                  <input
                    type="checkbox"
                    checked={confirmedOverrideCheck}
                    onChange={(e) => setConfirmedOverrideCheck(e.target.checked)}
                    className="mt-0.5 rounded border-border"
                  />
                  <span>
                    Tôi xác nhận đã đối chiếu bằng chứng và thông báo kết quả tới người gửi.
                  </span>
                </label>
              </div>
            );
          })()}
          {actionModal?.kind === "violation" &&
            actionModal.mode === "resolve" &&
            ["JOB_POSTING", "COMPANY", "USER"].includes(
              (actionModal.item as ViolationReportItem).targetType
            ) && (
              <label className="flex items-center gap-2 rounded-lg border border-rose-500/35 bg-rose-500/10 p-3 text-xs text-foreground cursor-pointer">
                <input
                  type="checkbox"
                  checked={closeViolatingTarget}
                  onChange={(e) => setCloseViolatingTarget(e.target.checked)}
                  className="rounded border-border"
                />
                <span>
                  {(actionModal.item as ViolationReportItem).targetType === "JOB_POSTING"
                    ? "Đóng tin tuyển dụng vi phạm ngay sau khi xác nhận"
                    : (actionModal.item as ViolationReportItem).targetType === "COMPANY"
                      ? "Khóa doanh nghiệp vi phạm ngay sau khi xác nhận"
                      : "Khóa tài khoản người dùng vi phạm ngay sau khi xác nhận"}
                </span>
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
              variant={actionModal?.mode === "reject" ? "danger" : "primary"}
              isLoading={handleMutation.isPending}
              disabled={
                !reasonNote.trim() ||
                (actionModal?.kind === "evidence" &&
                  actionModal.mode === "resolve" &&
                  !confirmedOverrideCheck &&
                  !(
                    updatedScore.trim() !== "" ||
                    updatedTitle.trim() !== "" ||
                    verifiedAction !== ""
                  ))
              }
              onClick={() => handleMutation.mutate()}
            >
              {actionModal?.mode === "forward" ? "Chuyển cho Mentor" : "Xác nhận"}
            </Button>
          </div>
        </div>
      </Modal>
    </div>
  );
};
