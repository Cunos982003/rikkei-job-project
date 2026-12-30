import React, { useMemo, useState } from "react";
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import {
  Send,
  Bell,
  FileText,
  Users,
  Eye,
  Loader2,
  CheckCircle,
  AlertCircle,
  Clock,
  History,
  Plus,
  MessageSquare,
  LayoutDashboard,
  RefreshCw,
  Search,
  ChevronLeft,
  ChevronRight,
} from "lucide-react";
import { toast } from "sonner";
import {
  adminAnnouncementsApi,
  type SystemAnnouncement,
  type CreateSystemAnnouncementRequest,
  type PreviewRecipientsResponse,
} from "../../api/endpoints/admin-announcements.api";
import type { PaginatedData } from "../../api/types/api";
import {
  Card,
  CardHeader,
  CardTitle,
  CardDescription,
  CardContent,
} from "../../components/common/Card";
import { Button } from "../../components/common/Button";
import { Badge } from "../../components/common/Badge";
import { Input } from "../../components/ui/input";
import { Textarea } from "../../components/ui/textarea";
import { Dialog, DialogContent, DialogHeader, DialogTitle, DialogFooter } from "../../components/ui/dialog";
import { Tabs, TabsList, TabsTrigger, TabsContent } from "../../components/ui/tabs";
import { format } from "date-fns";
import { vi } from "date-fns/locale";
import { shouldToastInCatch } from "@/utils/jobSafety";

const ROLE_LABELS: Record<string, string> = {
  CANDIDATE: "Ứng viên",
  HR: "HR",
  MENTOR: "Mentor",
  STAFF: "Cán bộ",
  ADMIN: "Admin",
};

const STATUS_CONFIG: Record<SystemAnnouncement["status"], { variant: "default" | "verified" | "warning" | "danger" | "outline"; label: string; icon: React.ReactNode }> = {
  DRAFT: { variant: "outline", label: "Nháp", icon: <FileText className="h-3 w-3" /> },
  SENDING: { variant: "default", label: "Đang gửi", icon: <Loader2 className="h-3 w-3 animate-spin" /> },
  SENT: { variant: "verified", label: "Đã gửi", icon: <CheckCircle className="h-3 w-3" /> },
  FAILED: { variant: "danger", label: "Thất bại", icon: <AlertCircle className="h-3 w-3" /> },
};

function formatDate(iso?: string): string {
  if (!iso) return "—";
  try {
    return format(new Date(iso), "dd/MM/yyyy HH:mm", { locale: vi });
  } catch {
    return iso;
  }
}

function formatRoles(targetRoles: string): string {
  if (!targetRoles || targetRoles.trim() === "") {
    return "Tất cả vai trò";
  }
  return targetRoles
    .split(",")
    .map((r) => ROLE_LABELS[r.trim()] || r.trim())
    .join(", ");
}

function StatusBadge({ status }: { status: SystemAnnouncement["status"] }) {
  const config = STATUS_CONFIG[status];
  return (
    <Badge variant={config.variant} className="gap-1">
      {config.icon}
      {config.label}
    </Badge>
  );
}

export const AdminAnnouncementsPage: React.FC = () => {
  const queryClient = useQueryClient();
  const [activeTab, setActiveTab] = useState<string>("compose");
  const [historySearch, setHistorySearch] = useState<string>("");
  const [historyStatusFilter, setHistoryStatusFilter] = useState<"" | SystemAnnouncement["status"]>("");
  const [historySort, setHistorySort] = useState<"newest" | "oldest" | "title_asc">("newest");
  const [page, setPage] = useState(0);
  const [pageSize] = useState(20);
  const [composeForm, setComposeForm] = useState<CreateSystemAnnouncementRequest>({
    title: "",
    content: "",
    targetRoles: "",
  });
  const [previewDialogOpen, setPreviewDialogOpen] = useState(false);
  const [previewData, setPreviewData] = useState<PreviewRecipientsResponse | null>(null);
  const [previewLoading, setPreviewLoading] = useState(false);
  const [selectedAnnouncement, setSelectedAnnouncement] = useState<SystemAnnouncement | null>(null);
  const [detailDialogOpen, setDetailDialogOpen] = useState(false);
  const [confirmSendDialogOpen, setConfirmSendDialogOpen] = useState(false);

  const selectedRolesList = composeForm.targetRoles
    ? composeForm.targetRoles.split(",").map((r) => r.trim()).filter(Boolean)
    : [];

  const toggleRole = (role: string) => {
    const next = selectedRolesList.includes(role)
      ? selectedRolesList.filter((r) => r !== role)
      : [...selectedRolesList, role];
    setComposeForm((prev) => ({ ...prev, targetRoles: next.join(",") }));
  };

  // Live expected recipient preview for Compose tab
  const livePreviewQuery = useQuery<PreviewRecipientsResponse>({
    queryKey: ["admin-announcements-live-preview", composeForm.targetRoles || "ALL"],
    queryFn: () => adminAnnouncementsApi.previewRecipientsByRoles(composeForm.targetRoles || ""),
    staleTime: 10 * 1000,
    retry: 1,
  });

  // Fetch announcements
  const { data: announcementsData, isLoading, isError, refetch } = useQuery<PaginatedData<SystemAnnouncement>>({
    queryKey: ["admin-announcements", page, pageSize],
    queryFn: () => adminAnnouncementsApi.getAllAnnouncements(page, pageSize),
    staleTime: 30 * 1000,
    refetchInterval: (query) =>
      query.state.data?.items?.some((item) => item.status === "SENDING") ? 3000 : false,
    refetchIntervalInBackground: false,
  });

  // Create announcement mutation (draft)
  const createMutation = useMutation({
    mutationFn: adminAnnouncementsApi.createAnnouncement,
    onSuccess: () => {
      toast.success("Đã lưu nháp thông báo");
      setComposeForm({ title: "", content: "", targetRoles: "" });
      queryClient.invalidateQueries({ queryKey: ["admin-announcements"] });
    },
    onError: (error: any) => {
      if (shouldToastInCatch(error)) {
        toast.error(error?.response?.data?.message || "Không thể tạo thông báo");
      }
    },
  });

  // Create & Send immediately mutation
  const createAndSendMutation = useMutation({
    mutationFn: async (req: CreateSystemAnnouncementRequest) => {
      const created = await adminAnnouncementsApi.createAnnouncement(req);
      return adminAnnouncementsApi.sendAnnouncement(created.id);
    },
    onSuccess: () => {
      toast.success("Đã phát thông báo toàn hệ thống");
      setConfirmSendDialogOpen(false);
      setComposeForm({ title: "", content: "", targetRoles: "" });
      setActiveTab("history");
      queryClient.invalidateQueries({ queryKey: ["admin-announcements"] });
    },
    onError: (error: any) => {
      if (shouldToastInCatch(error)) {
        toast.error(error?.response?.data?.message || "Không thể gửi thông báo");
      }
    },
  });

  // Send announcement mutation
  const sendMutation = useMutation({
    mutationFn: adminAnnouncementsApi.sendAnnouncement,
    onSuccess: () => {
      toast.success("Đã bắt đầu gửi thông báo");
      queryClient.invalidateQueries({ queryKey: ["admin-announcements"] });
      if (selectedAnnouncement?.id) {
        setSelectedAnnouncement(null);
        setDetailDialogOpen(false);
      }
    },
    onError: (error: any) => {
      if (shouldToastInCatch(error)) {
        toast.error(error?.response?.data?.message || "Không thể gửi thông báo");
      }
    },
  });

  // Retry failed/stuck announcement mutation
  const retryMutation = useMutation({
    mutationFn: (id: string) => adminAnnouncementsApi.retryAnnouncement(id),
    onSuccess: () => {
      toast.success("Đã gửi lại thông báo hệ thống");
      queryClient.invalidateQueries({ queryKey: ["admin-announcements"] });
    },
    onError: (error: any) => {
      if (shouldToastInCatch(error)) {
        toast.error(error?.response?.data?.message || "Không thể gửi lại thông báo");
      }
    },
  });

  // Preview recipients mutation
  const previewMutation = useMutation({
    mutationFn: (id?: string) =>
      id ? adminAnnouncementsApi.previewRecipients(id) : adminAnnouncementsApi.previewRecipientsByRoles(composeForm.targetRoles || ""),
    onSuccess: (data) => {
      setPreviewData(data);
      setPreviewDialogOpen(true);
    },
    onError: (error: any) => {
      if (shouldToastInCatch(error)) {
        toast.error(error?.response?.data?.message || "Không thể xem trước người nhận");
      }
    },
  });

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!composeForm.title.trim() || !composeForm.content.trim()) {
      toast.error("Vui lòng điền đầy đủ tiêu đề và nội dung");
      return;
    }
    createMutation.mutate(composeForm);
  };

  const handleOpenConfirmSend = () => {
    if (!composeForm.title.trim() || !composeForm.content.trim()) {
      toast.error("Vui lòng điền đầy đủ tiêu đề và nội dung");
      return;
    }
    setConfirmSendDialogOpen(true);
  };

  const handlePreview = async (id?: string) => {
    setPreviewLoading(true);
    try {
      await previewMutation.mutateAsync(id);
    } finally {
      setPreviewLoading(false);
    }
  };

  const handleSend = (id: string) => {
    sendMutation.mutate(id);
  };

  const handleViewDetail = (announcement: SystemAnnouncement) => {
    setSelectedAnnouncement(announcement);
    setDetailDialogOpen(true);
  };

  const rawAnnouncements = useMemo(() => announcementsData?.items ?? [], [announcementsData?.items]);
  const announcements = useMemo(() => {
    const q = historySearch.trim().toLowerCase();
    const list = rawAnnouncements.filter((a) => {
      if (historyStatusFilter && a.status !== historyStatusFilter) return false;
      if (!q) return true;
      return (
        (a.title || "").toLowerCase().includes(q) ||
        (a.content || "").toLowerCase().includes(q) ||
        (a.targetRoles || "").toLowerCase().includes(q)
      );
    });
    list.sort((a, b) => {
      if (historySort === "oldest") {
        return new Date(a.createdAt || 0).getTime() - new Date(b.createdAt || 0).getTime();
      }
      if (historySort === "title_asc") {
        return (a.title || "").localeCompare(b.title || "", "vi");
      }
      return new Date(b.createdAt || 0).getTime() - new Date(a.createdAt || 0).getTime();
    });
    return list;
  }, [rawAnnouncements, historySearch, historyStatusFilter, historySort]);
  const totalPages = Math.max(1, announcementsData?.pagination?.totalPages ?? 1);
  const totalElements = announcementsData?.pagination?.totalElements ?? rawAnnouncements.length;

  return (
    <div className="w-full space-y-6">
      {/* Header */}
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between border-b border-border pb-4">
        <div>
          <h1 className="text-2xl font-bold text-foreground flex items-center gap-2.5">
            <Bell className="h-6 w-6 text-primary" />
            Thông Báo Toàn Hệ Thống
          </h1>
          <p className="mt-1 text-sm text-muted">
            Soạn thảo và gửi thông báo đến người dùng theo vai trò (CANDIDATE, HR, MENTOR, STAFF, ADMIN)
          </p>
        </div>
        <div className="flex items-center gap-2">
          <Button variant="outline" size="sm" leftIcon={<RefreshCw className={`h-4 w-4 ${isLoading ? "animate-spin" : ""}`} />} onClick={() => refetch()} disabled={isLoading}>
            Làm mới
          </Button>
        </div>
      </div>

      {/* Tabs */}
      <Tabs value={activeTab} onValueChange={setActiveTab} className="w-full">
        <TabsList className="grid w-full grid-cols-2">
          <TabsTrigger value="compose">
            <MessageSquare className="h-4 w-4 mr-2" />
            Soạn thảo
          </TabsTrigger>
          <TabsTrigger value="history">
            <History className="h-4 w-4 mr-2" />
            Lịch sử ({totalElements})
          </TabsTrigger>
        </TabsList>

        {/* Compose Tab */}
        <TabsContent value="compose" className="mt-4">
          <Card>
            <CardHeader>
              <CardTitle className="flex items-center gap-2">
                <Plus className="h-5 w-5" />
                Tạo thông báo mới
              </CardTitle>
              <CardDescription>
                Thông báo sẽ được gửi theo thời gian thực qua Notification Bell đến tất cả người dùng thuộc vai trò được chọn
              </CardDescription>
            </CardHeader>
            <CardContent>
              <form onSubmit={handleSubmit} className="space-y-4">
                <div>
                  <label htmlFor="title" className="block text-sm font-medium mb-1">
                    Tiêu đề <span className="text-rose-500">*</span>
                  </label>
                  <Input
                    id="title"
                    value={composeForm.title}
                    onChange={(e) => setComposeForm({ ...composeForm, title: e.target.value })}
                    placeholder="Nhập tiêu đề thông báo..."
                    maxLength={255}
                    className="w-full"
                  />
                  <p className="text-xs text-muted mt-1">Tối đa 255 ký tự ({composeForm.title.length}/255)</p>
                </div>

                <div>
                  <label htmlFor="content" className="block text-sm font-medium mb-1">
                    Nội dung <span className="text-rose-500">*</span>
                  </label>
                  <Textarea
                    id="content"
                    value={composeForm.content}
                    onChange={(e) => setComposeForm({ ...composeForm, content: e.target.value })}
                    placeholder="Nhập nội dung thông báo..."
                    rows={6}
                    className="w-full"
                  />
                </div>

                <div>
                  <label className="block text-sm font-medium mb-2">
                    Vai trò nhận thông báo (không chọn = gửi tất cả)
                  </label>
                  <div className="flex flex-wrap gap-2">
                    <button
                      type="button"
                      onClick={() => setComposeForm((prev) => ({ ...prev, targetRoles: "" }))}
                      className={`rounded-lg border px-3 py-1.5 text-xs font-medium transition-colors cursor-pointer ${
                        selectedRolesList.length === 0
                          ? "border-primary bg-primary text-white"
                          : "border-border bg-surface text-foreground hover:bg-slate-50"
                      }`}
                    >
                      Tất cả vai trò
                    </button>
                    {Object.entries(ROLE_LABELS).map(([roleKey, roleLabel]) => {
                      const active = selectedRolesList.includes(roleKey);
                      return (
                        <button
                          key={roleKey}
                          type="button"
                          onClick={() => toggleRole(roleKey)}
                          className={`rounded-lg border px-3 py-1.5 text-xs font-medium transition-colors cursor-pointer ${
                            active
                              ? "border-primary bg-primary text-white"
                              : "border-border bg-surface text-foreground hover:bg-slate-50"
                          }`}
                        >
                          {roleLabel} ({roleKey})
                        </button>
                      );
                    })}
                  </div>

                  {/* Expected recipients box */}
                  <div className="mt-3 rounded-lg border border-border bg-slate-50 px-3.5 py-2.5 flex flex-wrap items-center justify-between gap-2 text-xs">
                    <div className="flex items-center gap-2">
                      <Users className="h-4 w-4 text-primary" />
                      <span className="text-muted">Số người nhận dự kiến (tài khoản ACTIVE):</span>
                      {livePreviewQuery.isLoading ? (
                        <Loader2 className="h-3.5 w-3.5 animate-spin text-muted" />
                      ) : (
                        <strong className="text-sm text-foreground">
                          {livePreviewQuery.data?.totalRecipients ?? 0} người dùng
                        </strong>
                      )}
                    </div>
                    {livePreviewQuery.data?.byRole && (
                      <div className="flex flex-wrap gap-1.5">
                        {Object.entries(livePreviewQuery.data.byRole).map(([r, cnt]) => (
                          <Badge key={r} variant="outline" size="sm">
                            {ROLE_LABELS[r] || r}: {cnt}
                          </Badge>
                        ))}
                      </div>
                    )}
                  </div>
                </div>

                <div className="flex flex-wrap gap-3 pt-4">
                  <Button
                    type="button"
                    onClick={handleOpenConfirmSend}
                    disabled={createAndSendMutation.isPending || createMutation.isPending}
                  >
                    <Send className="h-4 w-4 mr-2" />
                    Gửi thông báo ngay
                  </Button>

                  <Button
                    type="submit"
                    variant="outline"
                    disabled={createMutation.isPending || createAndSendMutation.isPending}
                  >
                    {createMutation.isPending ? (
                      <>
                        <Loader2 className="h-4 w-4 animate-spin mr-2" />
                        Đang lưu...
                      </>
                    ) : (
                      <>
                        <FileText className="h-4 w-4 mr-2" />
                        Lưu bản nháp
                      </>
                    )}
                  </Button>

                  <Button
                    type="button"
                    variant="ghost"
                    onClick={() => void handlePreview()}
                    disabled={previewLoading}
                  >
                    {previewLoading ? (
                      <>
                        <Loader2 className="h-4 w-4 animate-spin mr-2" />
                        Đang xem trước...
                      </>
                    ) : (
                      <>
                        <Eye className="h-4 w-4 mr-2" />
                        Chi tiết người nhận
                      </>
                    )}
                  </Button>
                </div>

                <Dialog open={confirmSendDialogOpen} onOpenChange={setConfirmSendDialogOpen}>
                  <DialogContent>
                    <DialogHeader>
                      <DialogTitle>Xác nhận gửi thông báo toàn hệ thống</DialogTitle>
                    </DialogHeader>
                    <div className="space-y-3 py-2 text-sm">
                      <p>
                        <span className="text-muted">Tiêu đề: </span>
                        <strong className="text-foreground">{composeForm.title}</strong>
                      </p>
                      <p>
                        <span className="text-muted">Nhóm nhận: </span>
                        <strong className="text-foreground">{formatRoles(composeForm.targetRoles || "")}</strong>
                      </p>
                      <p>
                        <span className="text-muted">Số người nhận dự kiến: </span>
                        <strong className="text-primary">
                          {livePreviewQuery.data?.totalRecipients ?? 0} tài khoản ACTIVE
                        </strong>
                      </p>
                    </div>
                    <DialogFooter>
                      <Button
                        type="button"
                        variant="outline"
                        onClick={() => setConfirmSendDialogOpen(false)}
                        disabled={createAndSendMutation.isPending}
                      >
                        Hủy
                      </Button>
                      <Button
                        type="button"
                        onClick={() => createAndSendMutation.mutate(composeForm)}
                        disabled={createAndSendMutation.isPending}
                      >
                        {createAndSendMutation.isPending ? (
                          <>
                            <Loader2 className="h-4 w-4 animate-spin mr-2" />
                            Đang gửi...
                          </>
                        ) : (
                          "Xác nhận gửi"
                        )}
                      </Button>
                    </DialogFooter>
                  </DialogContent>
                </Dialog>
              </form>
            </CardContent>
          </Card>
        </TabsContent>

        {/* History Tab */}
        <TabsContent value="history" className="mt-4">
          <Card>
            <CardHeader className="space-y-3">
              <div>
                <CardTitle className="flex items-center gap-2">
                  <LayoutDashboard className="h-5 w-5" />
                  Danh sách thông báo đã tạo
                </CardTitle>
                <CardDescription>
                  Quản lý và theo dõi trạng thái gửi các thông báo hệ thống
                </CardDescription>
              </div>
              <div className="flex flex-col sm:flex-row gap-2">
                <div className="relative flex-1">
                  <Search className="h-4 w-4 text-muted absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
                  <input
                    type="text"
                    value={historySearch}
                    onChange={(e) => setHistorySearch(e.target.value)}
                    placeholder="Tìm theo tiêu đề, nội dung hoặc vai trò..."
                    className="w-full pl-9 pr-3 py-2 text-xs rounded-lg border border-border bg-surface text-foreground placeholder:text-muted outline-none focus:border-primary"
                  />
                </div>
                <select
                  aria-label="Lọc trạng thái thông báo"
                  value={historyStatusFilter}
                  onChange={(e) => setHistoryStatusFilter(e.target.value as "" | SystemAnnouncement["status"])}
                  className="rounded-lg border border-border bg-surface px-3 py-2 text-xs text-foreground outline-none focus:border-primary"
                >
                  <option value="">Tất cả trạng thái</option>
                  <option value="SENT">Đã gửi</option>
                  <option value="DRAFT">Nháp</option>
                  <option value="SENDING">Đang gửi</option>
                  <option value="FAILED">Thất bại</option>
                </select>
                <select
                  aria-label="Sắp xếp thông báo"
                  value={historySort}
                  onChange={(e) => setHistorySort(e.target.value as typeof historySort)}
                  className="rounded-lg border border-border bg-surface px-3 py-2 text-xs text-foreground outline-none focus:border-primary"
                >
                  <option value="newest">Mới nhất</option>
                  <option value="oldest">Cũ nhất</option>
                  <option value="title_asc">Tiêu đề A → Z</option>
                </select>
              </div>
            </CardHeader>
            <CardContent>
              {isLoading ? (
                <div className="space-y-4">
                  {[...Array(5)].map((_, i) => (
                    <div key={i} className="animate-pulse flex items-center gap-4 p-4 border rounded-lg">
                      <div className="h-4 w-48 bg-slate-200 rounded" />
                      <div className="h-4 w-24 bg-slate-200 rounded ml-auto" />
                    </div>
                  ))}
                </div>
              ) : isError ? (
                <div className="text-center py-8 text-rose-600">
                  <AlertCircle className="h-8 w-8 mx-auto mb-2" />
                  <p>Không thể tải danh sách thông báo</p>
                  <Button variant="outline" size="sm" className="mt-2" onClick={() => refetch()}>
                    Thử lại
                  </Button>
                </div>
              ) : announcements.length === 0 ? (
                <div className="text-center py-12">
                  <Bell className="h-12 w-12 text-muted mx-auto mb-4 opacity-50" />
                  <h3 className="text-lg font-medium text-muted">Chưa có thông báo nào</h3>
                  <p className="text-sm text-muted mt-1">Hãy chuyển tab "Soạn thảo" để tạo thông báo đầu tiên</p>
                </div>
              ) : (
                <>
                  <div className="space-y-3">
                    {announcements.map((announcement) => (
                      <div
                        key={announcement.id}
                        className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4 p-4 border rounded-lg hover:bg-slate-50 transition-colors"
                      >
                        <div className="flex-1 min-w-0">
                          <div className="flex items-center gap-3 flex-wrap">
                            <h4 className="font-semibold text-foreground truncate">{announcement.title}</h4>
                            <StatusBadge status={announcement.status} />
                          </div>
                          <p className="text-sm text-muted mt-1 line-clamp-1">{announcement.content}</p>
                          <div className="flex flex-wrap items-center gap-3 mt-2 text-xs text-muted">
                            <span className="flex items-center gap-1">
                              <Users className="h-3 w-3" />
                              Vai trò: {formatRoles(announcement.targetRoles)}
                            </span>
                            <span className="flex items-center gap-1">
                              <Clock className="h-3 w-3" />
                              Tạo: {formatDate(announcement.createdAt)}
                            </span>
                            {announcement.sentAt && (
                              <span className="flex items-center gap-1">
                                <Send className="h-3 w-3" />
                                Gửi: {formatDate(announcement.sentAt)}
                              </span>
                            )}
                            {announcement.recipientCount > 0 && (
                              <span className="flex items-center gap-1 text-emerald-600">
                                <CheckCircle className="h-3 w-3" />
                                {announcement.recipientCount} người nhận
                              </span>
                            )}
                          </div>
                          {announcement.errorMessage && (
                            <p className="text-xs text-rose-500 mt-1 flex items-center gap-1">
                              <AlertCircle className="h-3 w-3" />
                              Lỗi: {announcement.errorMessage}
                            </p>
                          )}
                        </div>
                        <div className="flex items-center gap-2 sm:ml-4">
                          <Button
                            variant="outline"
                            size="sm"
                            onClick={() => handleViewDetail(announcement)}
                          >
                            <Eye className="h-4 w-4" />
                          </Button>
                          {announcement.status === "DRAFT" && (
                            <Button
                              variant="outline"
                              size="sm"
                              onClick={() => handleSend(announcement.id)}
                              disabled={sendMutation.isPending}
                            >
                              {sendMutation.isPending ? (
                                <Loader2 className="h-4 w-4 animate-spin" />
                              ) : (
                                <>
                                  <Send className="h-4 w-4 mr-1" />
                                  Gửi
                                </>
                              )}
                            </Button>
                          )}
                          {announcement.status === "FAILED" && (
                            <Button
                              variant="outline"
                              size="sm"
                              onClick={() => retryMutation.mutate(announcement.id)}
                              disabled={retryMutation.isPending}
                            >
                              {retryMutation.isPending ? (
                                <Loader2 className="h-4 w-4 animate-spin" />
                              ) : (
                                <>
                                  <RefreshCw className="h-4 w-4 mr-1" />
                                  Gửi lại
                                </>
                              )}
                            </Button>
                          )}
                        </div>
                      </div>
                    ))}
                  </div>

                  {/* Pagination */}
                  {totalPages > 1 && (
                    <div className="flex items-center justify-between mt-6 pt-4 border-t">
                      <p className="text-sm text-muted">
                        Trang {page + 1} / {totalPages} — Tổng {totalElements} thông báo
                      </p>
                      <div className="flex items-center gap-2">
                        <Button
                          variant="outline"
                          size="sm"
                          leftIcon={<ChevronLeft className="h-4 w-4" />}
                          onClick={() => setPage((p) => Math.max(0, p - 1))}
                          disabled={page === 0}
                        >
                          Trước
                        </Button>
                        <Button
                          variant="outline"
                          size="sm"
                          rightIcon={<ChevronRight className="h-4 w-4" />}
                          onClick={() => setPage((p) => Math.min(totalPages - 1, p + 1))}
                          disabled={page >= totalPages - 1}
                        >
                          Sau
                        </Button>
                      </div>
                    </div>
                  )}
                </>
              )}
            </CardContent>
          </Card>
        </TabsContent>
      </Tabs>

      {/* Preview Dialog */}
      <Dialog open={previewDialogOpen} onOpenChange={setPreviewDialogOpen}>
        <DialogContent className="sm:max-w-md">
          <DialogHeader>
            <DialogTitle>Xem trước người nhận</DialogTitle>
          </DialogHeader>
          <div className="space-y-4 py-2">
            {previewData ? (
              <>
                <div className="flex items-center justify-between p-3 bg-slate-50 rounded-lg">
                  <span className="text-sm font-medium text-muted">Tổng người nhận</span>
                  <span className="text-2xl font-bold text-foreground">{previewData.totalRecipients.toLocaleString()}</span>
                </div>
                {Object.entries(previewData.byRole).length > 0 && (
                  <div className="space-y-2">
                    <p className="text-sm font-medium text-muted">Chi tiết theo vai trò:</p>
                    {Object.entries(previewData.byRole).map(([role, count]) => (
                      <div key={role} className="flex items-center justify-between text-sm">
                        <span className="text-muted">{ROLE_LABELS[role] || role}</span>
                        <span className="font-medium text-foreground">{count.toLocaleString()}</span>
                      </div>
                    ))}
                  </div>
                )}
              </>
            ) : (
              <div className="flex items-center justify-center py-8">
                <Loader2 className="h-8 w-8 animate-spin text-primary" />
              </div>
            )}
          </div>
          <DialogFooter>
            <Button onClick={() => setPreviewDialogOpen(false)}>Đóng</Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      {/* Detail Dialog */}
      <Dialog open={detailDialogOpen} onOpenChange={setDetailDialogOpen}>
        <DialogContent className="max-w-2xl">
          <DialogHeader>
            <DialogTitle>{selectedAnnouncement?.title}</DialogTitle>
          </DialogHeader>
          {selectedAnnouncement && (
            <div className="space-y-4 py-2">
              <div className="flex items-center gap-2">
                <StatusBadge status={selectedAnnouncement.status} />
                <span className="text-sm text-muted">{selectedAnnouncement.id}</span>
              </div>

              <div className="space-y-3 text-sm">
                <div>
                  <p className="text-muted">Nội dung</p>
                  <p className="whitespace-pre-wrap">{selectedAnnouncement.content}</p>
                </div>

                <div className="grid grid-cols-2 gap-4 text-xs">
                  <div>
                    <p className="text-muted">Vai trò nhận</p>
                    <p>{formatRoles(selectedAnnouncement.targetRoles)}</p>
                  </div>
                  <div>
                    <p className="text-muted">Người tạo</p>
                    <p>{selectedAnnouncement.createdBy}</p>
                  </div>
                  <div>
                    <p className="text-muted">Thời gian tạo</p>
                    <p>{formatDate(selectedAnnouncement.createdAt)}</p>
                  </div>
                  {selectedAnnouncement.sentAt && (
                    <div>
                      <p className="text-muted">Thời gian gửi</p>
                      <p>{formatDate(selectedAnnouncement.sentAt)}</p>
                    </div>
                  )}
                  {selectedAnnouncement.completedAt && (
                    <div>
                      <p className="text-muted">Hoàn tất</p>
                      <p>{formatDate(selectedAnnouncement.completedAt)}</p>
                    </div>
                  )}
                  {selectedAnnouncement.recipientCount > 0 && (
                    <div>
                      <p className="text-muted">Số người nhận</p>
                      <p className="text-emerald-600 font-medium">{selectedAnnouncement.recipientCount.toLocaleString()}</p>
                    </div>
                  )}
                </div>

                {selectedAnnouncement.errorMessage && (
                  <div className="p-3 bg-rose-50 border border-rose-200 rounded-lg">
                    <p className="text-sm text-rose-700 flex items-center gap-2">
                      <AlertCircle className="h-4 w-4" />
                      <span>Lỗi: {selectedAnnouncement.errorMessage}</span>
                    </p>
                  </div>
                )}
              </div>
            </div>
          )}
          <DialogFooter>
            <Button variant="outline" onClick={() => setDetailDialogOpen(false)}>
              Đóng
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </div>
  );
};

export default AdminAnnouncementsPage;