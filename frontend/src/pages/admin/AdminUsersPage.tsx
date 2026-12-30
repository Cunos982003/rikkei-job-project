import { useEffect, useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  AlertTriangle,
  CheckCircle2,
  Copy,
  History,
  KeyRound,
  Lock,
  Monitor,
  Plus,
  RefreshCw,
  Search,
  Shield,
  ShieldAlert,
  Unlock,
  Users,
  X,
} from "lucide-react";
import { toast } from "sonner";
import {
  adminUsersApi,
  type AdminUserItem,
  type AdminUserRole,
  type AdminUserStatus,
} from "@/api/endpoints/adminUsers.api";
import { useAuthStore } from "@/store/useAuthStore";
import { Badge } from "@/components/common/Badge";
import { Button } from "@/components/common/Button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/common/Card";
import { Input } from "@/components/common/Input";
import { Modal } from "@/components/common/Modal";
import { Skeleton } from "@/components/feedback/Skeleton";
import {
  ROLE_DISPLAY_META,
  formatIpAddress,
  formatLoginStatus,
  parseUserAgentSummary,
  translateLoginFailureReason,
} from "./utils/userManagementFormatter";
import { shouldToastInCatch } from "@/utils/jobSafety";

const ROLE_OPTIONS: { value: "" | AdminUserRole; label: string }[] = [
  { value: "", label: "Tất cả vai trò" },
  { value: "CANDIDATE", label: "Ứng viên" },
  { value: "HR", label: "Nhà tuyển dụng" },
  { value: "MENTOR", label: "Mentor" },
  { value: "STAFF", label: "Giáo vụ" },
  { value: "ADMIN", label: "Quản trị" },
];

const ALL_ROLES: AdminUserRole[] = ["CANDIDATE", "HR", "MENTOR", "STAFF", "ADMIN"];

function extractApiError(err: unknown, fallback: string): string {
  const e = err as { response?: { data?: { message?: string } }; message?: string };
  return e?.response?.data?.message || e?.message || fallback;
}

function formatDateTime(iso: string | null | undefined, includeSeconds = false) {
  if (!iso) return "Chưa đăng nhập";
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return "—";
  return date.toLocaleString("vi-VN", {
    hour: "2-digit",
    minute: "2-digit",
    ...(includeSeconds ? { second: "2-digit" } : {}),
    day: "2-digit",
    month: "2-digit",
    year: "numeric",
  });
}

export function AdminUsersPage() {
  const queryClient = useQueryClient();
  const currentUserId = useAuthStore((s) => s.user?.id);

  const [roleFilter, setRoleFilter] = useState<"" | AdminUserRole>("");
  const [statusFilter, setStatusFilter] = useState<"" | AdminUserStatus>("");
  const [searchInput, setSearchInput] = useState("");
  const [debouncedSearch, setDebouncedSearch] = useState("");
  const [sortBy, setSortBy] = useState<"default" | "name_asc" | "email_asc" | "last_login_desc">("default");
  const [page, setPage] = useState(0);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setDebouncedSearch(searchInput);
    }, 300);
    return () => window.clearTimeout(timer);
  }, [searchInput]);

  // Modals
  const [createOpen, setCreateOpen] = useState(false);
  const [createForm, setCreateForm] = useState<{
    email: string;
    fullName: string;
    role: "STAFF" | "MENTOR" | "ADMIN";
  }>({ email: "", fullName: "", role: "STAFF" });

  const [lockingUser, setLockingUser] = useState<AdminUserItem | null>(null);
  const [lockReason, setLockReason] = useState("");

  const [roleTarget, setRoleTarget] = useState<AdminUserItem | null>(null);
  const [newRole, setNewRole] = useState<AdminUserRole>("STAFF");
  const [roleReason, setRoleReason] = useState("");

  const [historyTarget, setHistoryTarget] = useState<AdminUserItem | null>(null);
  const [resetPwTarget, setResetPwTarget] = useState<AdminUserItem | null>(null);
  const [tempPasswordInfo, setTempPasswordInfo] = useState<{
    email: string;
    password: string;
    emailSent: boolean;
  } | null>(null);

  const { data: summaryRes, refetch: refetchSummary } = useQuery({
    queryKey: ["adminUsersSummary"],
    queryFn: () => adminUsersApi.getSummary(),
  });

  const { data, isLoading, isError, refetch } = useQuery({
    queryKey: ["adminUsers", roleFilter, statusFilter, debouncedSearch, page],
    queryFn: () =>
      adminUsersApi.listUsers({
        role: roleFilter,
        status: statusFilter,
        q: debouncedSearch,
        page,
        size: 20,
      }),
  });

  const {
    data: historyRes,
    isLoading: historyLoading,
    isFetching: historyFetching,
    refetch: refetchHistory,
  } = useQuery({
    queryKey: ["adminUserLoginHistory", historyTarget?.id],
    enabled: Boolean(historyTarget?.id),
    queryFn: () => adminUsersApi.getLoginHistory(historyTarget!.id),
    staleTime: 0,
    refetchOnMount: "always",
  });

  const refreshAll = () => {
    void refetch();
    void refetchSummary();
  };

  const invalidateUsers = () => {
    void queryClient.invalidateQueries({ queryKey: ["adminUsers"] });
    void queryClient.invalidateQueries({ queryKey: ["adminUsersSummary"] });
  };

  const createMutation = useMutation({
    mutationFn: () => adminUsersApi.createInternalUser(createForm),
    onSuccess: (res) => {
      toast.success("Đã tạo tài khoản nội bộ thành công");
      invalidateUsers();
      setCreateOpen(false);
      setCreateForm({ email: "", fullName: "", role: "STAFF" });
      if (res.data.temporaryPassword) {
        setTempPasswordInfo({
          email: res.data.email,
          password: res.data.temporaryPassword,
          emailSent: Boolean(res.data.emailSent),
        });
      }
    },
    onError: (err: unknown) => {
      if (shouldToastInCatch(err)) {
        toast.error(extractApiError(err, "Không thể tạo tài khoản"));
      }
    },
  });

  const lockMutation = useMutation({
    mutationFn: () => adminUsersApi.lockUser(lockingUser!.id, lockReason.trim()),
    onSuccess: () => {
      toast.success("Đã khóa tài khoản và thu hồi phiên đăng nhập");
      invalidateUsers();
      setLockingUser(null);
      setLockReason("");
    },
    onError: (err: unknown) => {
      if (shouldToastInCatch(err)) {
        toast.error(extractApiError(err, "Không thể khóa tài khoản"));
      }
    },
  });

  const unlockMutation = useMutation({
    mutationFn: (id: string) => adminUsersApi.unlockUser(id),
    onSuccess: () => {
      toast.success("Đã mở khóa tài khoản");
      invalidateUsers();
    },
    onError: (err: unknown) => {
      if (shouldToastInCatch(err)) {
        toast.error(extractApiError(err, "Không thể mở khóa tài khoản"));
      }
    },
  });

  const resetPwMutation = useMutation({
    mutationFn: (id: string) => adminUsersApi.resetPassword(id),
    onSuccess: (res) => {
      toast.success("Đã cấp lại mật khẩu tạm thời");
      invalidateUsers();
      if (res.data.temporaryPassword) {
        setTempPasswordInfo({
          email: res.data.email,
          password: res.data.temporaryPassword,
          emailSent: Boolean(res.data.emailSent),
        });
      }
    },
    onError: (err: unknown) => {
      if (shouldToastInCatch(err)) {
        toast.error(extractApiError(err, "Không thể cấp lại mật khẩu"));
      }
    },
  });

  const changeRoleMutation = useMutation({
    mutationFn: () =>
      adminUsersApi.changeRole(roleTarget!.id, newRole, roleReason.trim() || undefined),
    onSuccess: () => {
      toast.success("Đã cập nhật vai trò người dùng");
      invalidateUsers();
      setRoleTarget(null);
      setRoleReason("");
    },
    onError: (err: unknown) => {
      if (shouldToastInCatch(err)) {
        toast.error(extractApiError(err, "Không thể đổi vai trò"));
      }
    },
  });

  const handleCopy = async (text: string, label: string) => {
    try {
      await navigator.clipboard.writeText(text);
      toast.success(`Đã sao chép ${label}`);
    } catch (_catchErr) {
      if (shouldToastInCatch(_catchErr)) {
        toast.error("Không thể sao chép vào bộ nhớ tạm");
      }
    }
  };

  const summary = summaryRes?.data;
  const internalCount =
    (summary?.byRole?.ADMIN ?? 0) +
    (summary?.byRole?.STAFF ?? 0) +
    (summary?.byRole?.MENTOR ?? 0);

  const pageData = data?.data;
  const users = useMemo(() => {
    const raw = pageData?.items ?? pageData?.content ?? [];
    const list = [...raw];
    if (sortBy === "name_asc") {
      list.sort((a, b) => (a.fullName || "").localeCompare(b.fullName || "", "vi"));
    } else if (sortBy === "email_asc") {
      list.sort((a, b) => (a.email || "").localeCompare(b.email || "", "vi"));
    } else if (sortBy === "last_login_desc") {
      list.sort((a, b) => new Date(b.lastLoginAt || 0).getTime() - new Date(a.lastLoginAt || 0).getTime());
    }
    return list;
  }, [pageData?.items, pageData?.content, sortBy]);
  const totalElements = pageData?.pagination?.totalElements ?? pageData?.totalElements ?? users.length;
  const totalPages = pageData?.pagination?.totalPages ?? pageData?.totalPages ?? 0;
  const historyItems = historyRes?.data ?? [];
  const historySuccessCount = historyItems.filter((i) => i.status === "SUCCESS").length;
  const historyFailedCount = historyItems.length - historySuccessCount;

  const hasActiveFilters = Boolean(roleFilter || statusFilter || searchInput.trim());

  return (
    <div className="space-y-4 pb-4">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 border-b border-border pb-3">
        <div>
          <h1 className="text-xl font-bold text-foreground flex items-center gap-2">
            <Users className="h-5 w-5 text-primary shrink-0" />
            Quản lý Tài khoản &amp; Phân quyền
          </h1>
          <p className="text-xs text-muted mt-0.5">
            Quản lý toàn bộ tài khoản người dùng, cấp tài khoản nội bộ, theo dõi lịch sử đăng nhập thời gian thực và thu hồi phiên tức thời.
          </p>
        </div>
        <div className="flex items-center gap-2">
          <Button
            variant="outline"
            size="sm"
            leftIcon={<RefreshCw className="h-4 w-4" />}
            onClick={refreshAll}
          >
            Làm mới
          </Button>
          <Button
            variant="primary"
            size="sm"
            leftIcon={<Plus className="h-4 w-4" />}
            onClick={() => setCreateOpen(true)}
          >
            Tạo tài khoản nội bộ
          </Button>
        </div>
      </div>

      {/* KPI Summary Cards */}
      {summary && (
        <div className="grid grid-cols-2 lg:grid-cols-4 gap-3">
          <Card>
            <CardContent className="p-3 flex items-center justify-between">
              <div>
                <p className="text-xs text-muted">Tổng tài khoản</p>
                <p className="text-xl font-bold text-foreground mt-0.5">{summary.totalUsers}</p>
              </div>
              <div className="h-9 w-9 rounded-lg bg-primary/10 text-primary flex items-center justify-center">
                <Users className="h-4 w-4" />
              </div>
            </CardContent>
          </Card>
          <Card>
            <CardContent className="p-3 flex items-center justify-between">
              <div>
                <p className="text-xs text-muted">Đang hoạt động</p>
                <p className="text-xl font-bold text-emerald-700 mt-0.5">{summary.activeUsers}</p>
              </div>
              <div className="h-9 w-9 rounded-lg bg-emerald-50 text-emerald-600 flex items-center justify-center">
                <CheckCircle2 className="h-4 w-4" />
              </div>
            </CardContent>
          </Card>
          <Card>
            <CardContent className="p-3 flex items-center justify-between">
              <div>
                <p className="text-xs text-muted">Đã khóa</p>
                <p className="text-xl font-bold text-rose-700 mt-0.5">{summary.lockedUsers}</p>
              </div>
              <div className="h-9 w-9 rounded-lg bg-rose-50 text-rose-600 flex items-center justify-center">
                <ShieldAlert className="h-4 w-4" />
              </div>
            </CardContent>
          </Card>
          <Card>
            <CardContent className="p-3 flex items-center justify-between">
              <div>
                <p className="text-xs text-muted">Tài khoản nội bộ</p>
                <p className="text-xl font-bold text-foreground mt-0.5">{internalCount}</p>
                <p className="text-[11px] text-muted">
                  Admin {summary.byRole?.ADMIN ?? 0} • Staff {summary.byRole?.STAFF ?? 0} • Mentor {summary.byRole?.MENTOR ?? 0}
                </p>
              </div>
              <div className="h-9 w-9 rounded-lg bg-slate-100 text-slate-700 flex items-center justify-center">
                <Shield className="h-4 w-4" />
              </div>
            </CardContent>
          </Card>
        </div>
      )}

      {/* Filters */}
      <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-3">
        <div className="flex flex-wrap gap-2">
          {ROLE_OPTIONS.map((opt) => {
            const count = opt.value
              ? summary?.byRole?.[opt.value]
              : summary?.totalUsers;
            return (
              <button
                key={opt.value || "ALL"}
                type="button"
                onClick={() => {
                  setRoleFilter(opt.value);
                  setPage(0);
                }}
                className={`px-3 py-1.5 rounded-full text-xs font-semibold border transition-colors cursor-pointer whitespace-nowrap ${
                  roleFilter === opt.value
                    ? "bg-primary text-white border-primary"
                    : "bg-surface text-foreground border-border hover:bg-slate-50"
                }`}
              >
                {opt.label}
                {typeof count === "number" ? ` (${count})` : ""}
              </button>
            );
          })}
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <select
            aria-label="Lọc theo trạng thái tài khoản"
            value={statusFilter}
            onChange={(e) => {
              setStatusFilter(e.target.value as "" | AdminUserStatus);
              setPage(0);
            }}
            className="rounded-lg border border-border bg-surface px-3 py-1.5 text-xs text-foreground outline-none focus:border-primary"
          >
            <option value="">Tất cả trạng thái</option>
            <option value="ACTIVE">Đang hoạt động</option>
            <option value="LOCKED">Đã khóa</option>
          </select>

          <select
            aria-label="Sắp xếp tài khoản"
            value={sortBy}
            onChange={(e) => setSortBy(e.target.value as typeof sortBy)}
            className="rounded-lg border border-border bg-surface px-3 py-1.5 text-xs text-foreground outline-none focus:border-primary"
          >
            <option value="default">Sắp xếp: Mặc định</option>
            <option value="name_asc">Họ tên A → Z</option>
            <option value="email_asc">Email A → Z</option>
            <option value="last_login_desc">Đăng nhập gần nhất</option>
          </select>

          <div className="relative w-64">
            <Search className="h-3.5 w-3.5 text-muted absolute left-3 top-1/2 -translate-y-1/2" />
            <input
              type="text"
              value={searchInput}
              onChange={(e) => {
                setSearchInput(e.target.value);
                setPage(0);
              }}
              placeholder="Tìm email hoặc họ tên..."
              className="w-full rounded-lg border border-border bg-surface pl-8 pr-3 py-1.5 text-xs text-foreground outline-none focus:border-primary"
            />
          </div>

          {hasActiveFilters && (
            <Button
              size="sm"
              variant="ghost"
              leftIcon={<X className="h-3.5 w-3.5" />}
              onClick={() => {
                setRoleFilter("");
                setStatusFilter("");
                setSearchInput("");
                setPage(0);
              }}
            >
              Xóa lọc
            </Button>
          )}
        </div>
      </div>

      <Card>
        <CardHeader>
          <CardTitle className="text-base">
            Danh sách tài khoản ({totalElements})
          </CardTitle>
        </CardHeader>
        <CardContent className="p-0">
          {isLoading ? (
            <div className="p-4 space-y-3">
              {[1, 2, 3, 4].map((i) => (
                <Skeleton key={i} className="h-12 rounded-lg" />
              ))}
            </div>
          ) : isError ? (
            <div className="p-8 text-center text-sm text-danger">
              Không thể tải danh sách tài khoản.
            </div>
          ) : users.length === 0 ? (
            <div className="p-8 text-center text-sm text-muted">
              Không tìm thấy tài khoản nào phù hợp.
            </div>
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead className="border-b border-border bg-slate-50 text-xs font-semibold text-muted uppercase">
                  <tr>
                    <th className="px-3 py-3">Họ và tên</th>
                    <th className="px-3 py-3">Email</th>
                    <th className="px-3 py-3">Vai trò</th>
                    <th className="px-3 py-3">Trạng thái</th>
                    <th className="px-3 py-3">Đăng nhập gần nhất</th>
                    <th className="px-3 py-3 text-right">Thao tác</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-border">
                  {users.map((u) => {
                    const isSelf = currentUserId === u.id;
                    const roleMeta = ROLE_DISPLAY_META[u.role];
                    return (
                      <tr key={u.id} className="hover:bg-slate-50/70 transition-colors">
                        <td className="px-3 py-3 font-medium text-foreground">
                          <div className="flex items-center gap-1.5">
                            <span className="block max-w-[180px] truncate" title={u.fullName}>
                              {u.fullName}
                            </span>
                            {isSelf && (
                              <Badge variant="outline" size="sm" title="Tài khoản bạn đang đăng nhập">
                                Bạn
                              </Badge>
                            )}
                          </div>
                          <div className="flex flex-wrap gap-1 mt-1">
                            {u.lmsUserId && (
                              <span className="text-[10px] px-1.5 py-0.5 rounded bg-blue-50 text-blue-700 border border-blue-200">
                                SSO LMS
                              </span>
                            )}
                            {u.mustChangePassword && (
                              <span className="text-[10px] px-1.5 py-0.5 rounded bg-amber-50 text-amber-700 border border-amber-200">
                                Chờ đổi mật khẩu
                              </span>
                            )}
                          </div>
                        </td>
                        <td className="px-3 py-3 text-muted">
                          <span className="block max-w-[220px] truncate" title={u.email}>
                            {u.email}
                          </span>
                        </td>
                        <td className="px-3 py-3">
                          <Badge variant={roleMeta?.variant ?? "default"} size="sm" title={roleMeta?.description}>
                            {roleMeta?.label ?? u.role}
                          </Badge>
                        </td>
                        <td className="px-3 py-3">
                          <div className="space-y-1">
                            <Badge
                              variant={u.status === "ACTIVE" ? "verified" : "danger"}
                              size="sm"
                              title={u.lockedReason || undefined}
                            >
                              {u.status === "ACTIVE" ? "Hoạt động" : "Đã khóa"}
                            </Badge>
                            {u.status === "LOCKED" && u.lockedReason && (
                              <p
                                className="text-[11px] text-rose-600 max-w-[160px] truncate"
                                title={u.lockedReason}
                              >
                                {u.lockedReason}
                              </p>
                            )}
                          </div>
                        </td>
                        <td className="px-3 py-3 text-xs text-muted whitespace-nowrap">
                          {formatDateTime(u.lastLoginAt)}
                        </td>
                        <td className="px-3 py-3">
                          <div className="flex items-center justify-end gap-1.5">
                            <Button
                              size="sm"
                              variant="outline"
                              leftIcon={<History className="h-3.5 w-3.5" />}
                              onClick={() => setHistoryTarget(u)}
                            >
                              Lịch sử
                            </Button>
                            <Button
                              size="sm"
                              variant="outline"
                              leftIcon={<Shield className="h-3.5 w-3.5" />}
                              disabled={isSelf}
                              title={isSelf ? "Không thể tự đổi quyền tài khoản đang đăng nhập" : "Đổi vai trò tài khoản"}
                              onClick={() => {
                                setRoleTarget(u);
                                setNewRole(u.role);
                                setRoleReason("");
                              }}
                            >
                              Đổi quyền
                            </Button>
                            <Button
                              size="sm"
                              variant="outline"
                              leftIcon={<KeyRound className="h-3.5 w-3.5" />}
                              disabled={isSelf}
                              title={isSelf ? "Hãy dùng chức năng đổi mật khẩu cá nhân" : "Cấp lại mật khẩu tạm thời"}
                              isLoading={resetPwMutation.isPending && resetPwMutation.variables === u.id}
                              onClick={() => setResetPwTarget(u)}
                            >
                              Cấp lại MK
                            </Button>
                            {u.status === "ACTIVE" ? (
                              <Button
                                size="sm"
                                variant="danger"
                                leftIcon={<Lock className="h-3.5 w-3.5" />}
                                disabled={isSelf}
                                title={isSelf ? "Không thể tự khóa tài khoản của chính mình" : "Khóa tài khoản và thu hồi phiên"}
                                onClick={() => {
                                  setLockingUser(u);
                                  setLockReason("");
                                }}
                              >
                                Khóa
                              </Button>
                            ) : (
                              <Button
                                size="sm"
                                variant="primary"
                                leftIcon={<Unlock className="h-3.5 w-3.5" />}
                                isLoading={unlockMutation.isPending && unlockMutation.variables === u.id}
                                onClick={() => unlockMutation.mutate(u.id)}
                              >
                                Mở khóa
                              </Button>
                            )}
                          </div>
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          )}

          {totalPages > 1 && (
            <div className="flex items-center justify-between px-4 py-3 border-t border-border text-xs text-muted">
              <span>
                Trang {page + 1} / {totalPages}
              </span>
              <div className="flex gap-2">
                <Button
                  size="sm"
                  variant="outline"
                  disabled={page <= 0}
                  onClick={() => setPage((p) => Math.max(0, p - 1))}
                >
                  Trang trước
                </Button>
                <Button
                  size="sm"
                  variant="outline"
                  disabled={page + 1 >= totalPages}
                  onClick={() => setPage((p) => p + 1)}
                >
                  Trang sau
                </Button>
              </div>
            </div>
          )}
        </CardContent>
      </Card>

      {/* Modal Tạo tài khoản nội bộ */}
      <Modal
        isOpen={createOpen}
        onClose={() => setCreateOpen(false)}
        title="Tạo tài khoản nội bộ"
        description="Cấp tài khoản Giáo vụ (STAFF), Mentor hoặc Quản trị (ADMIN) và gửi mật khẩu tạm qua email."
        footer={
          <>
            <Button variant="outline" size="sm" onClick={() => setCreateOpen(false)}>
              Hủy
            </Button>
            <Button
              variant="primary"
              size="sm"
              isLoading={createMutation.isPending}
              disabled={!createForm.email.trim() || !createForm.fullName.trim()}
              onClick={() => createMutation.mutate()}
            >
              Tạo tài khoản
            </Button>
          </>
        }
      >
        <div className="space-y-3">
          <Input
            label="Họ và tên *"
            value={createForm.fullName}
            onChange={(e) => setCreateForm({ ...createForm, fullName: e.target.value })}
            placeholder="Nguyễn Văn A"
          />
          <Input
            label="Email *"
            type="email"
            value={createForm.email}
            onChange={(e) => setCreateForm({ ...createForm, email: e.target.value })}
            placeholder="staff@rikkei.edu.vn"
          />
          <div>
            <label className="block text-xs font-semibold text-foreground mb-1">Vai trò *</label>
            <select
              value={createForm.role}
              onChange={(e) =>
                setCreateForm({
                  ...createForm,
                  role: e.target.value as "STAFF" | "MENTOR" | "ADMIN",
                })
              }
              className="w-full rounded-lg border border-border bg-surface px-3 py-2 text-xs text-foreground outline-none focus:border-primary"
            >
              <option value="STAFF">Giáo vụ / Vận hành (STAFF)</option>
              <option value="MENTOR">Giảng viên / Mentor (MENTOR)</option>
              <option value="ADMIN">Quản trị hệ thống (ADMIN)</option>
            </select>
            <p className="mt-1 text-[11px] text-muted">
              {ROLE_DISPLAY_META[createForm.role].description}
            </p>
          </div>
        </div>
      </Modal>

      {/* Modal Khóa tài khoản */}
      <Modal
        isOpen={Boolean(lockingUser)}
        onClose={() => setLockingUser(null)}
        title={`Khóa tài khoản: ${lockingUser?.email ?? ""}`}
        description="Tài khoản bị khóa sẽ bị thu hồi phiên đăng nhập (JWT) ngay lập tức."
        footer={
          <>
            <Button variant="outline" size="sm" onClick={() => setLockingUser(null)}>
              Hủy
            </Button>
            <Button
              variant="danger"
              size="sm"
              isLoading={lockMutation.isPending}
              disabled={!lockReason.trim()}
              onClick={() => lockMutation.mutate()}
            >
              Xác nhận khóa
            </Button>
          </>
        }
      >
        <Input
          label="Lý do khóa *"
          value={lockReason}
          onChange={(e) => setLockReason(e.target.value)}
          placeholder="Nhập lý do khóa tài khoản..."
        />
      </Modal>

      {/* Modal Đổi vai trò */}
      <Modal
        isOpen={Boolean(roleTarget)}
        onClose={() => setRoleTarget(null)}
        title={`Đổi vai trò: ${roleTarget?.email ?? ""}`}
        description="Sau khi đổi vai trò, phiên hiện tại sẽ bị thu hồi và người dùng cần đăng nhập lại để nhận quyền mới."
        footer={
          <>
            <Button variant="outline" size="sm" onClick={() => setRoleTarget(null)}>
              Hủy
            </Button>
            <Button
              variant="primary"
              size="sm"
              isLoading={changeRoleMutation.isPending}
              disabled={!roleTarget || newRole === roleTarget.role}
              onClick={() => changeRoleMutation.mutate()}
            >
              Lưu thay đổi
            </Button>
          </>
        }
      >
        <div className="space-y-3">
          {roleTarget && (
            <div className="rounded-lg border border-border bg-slate-50 px-3 py-2 text-xs text-muted flex items-center justify-between">
              <span>Vai trò hiện tại:</span>
              <Badge variant={ROLE_DISPLAY_META[roleTarget.role].variant} size="sm">
                {ROLE_DISPLAY_META[roleTarget.role].fullLabel}
              </Badge>
            </div>
          )}
          <div>
            <label className="block text-xs font-semibold text-foreground mb-1">Vai trò mới *</label>
            <select
              value={newRole}
              onChange={(e) => setNewRole(e.target.value as AdminUserRole)}
              className="w-full rounded-lg border border-border bg-surface px-3 py-2 text-xs text-foreground outline-none focus:border-primary"
            >
              {ALL_ROLES.map((r) => (
                <option key={r} value={r}>
                  {ROLE_DISPLAY_META[r].fullLabel}
                </option>
              ))}
            </select>
            <p className="mt-1 text-[11px] text-muted">
              {ROLE_DISPLAY_META[newRole].description}
            </p>
          </div>
          {roleTarget && newRole === "ADMIN" && roleTarget.role !== "ADMIN" && (
            <div className="rounded-lg border border-amber-200 bg-amber-50 p-2.5 text-xs text-amber-800 flex items-start gap-2">
              <AlertTriangle className="h-4 w-4 shrink-0 mt-0.5 text-amber-600" />
              <span>
                Tài khoản được cấp quyền <strong>Quản trị hệ thống (ADMIN)</strong> sẽ có toàn quyền quản lý tài khoản, cấu hình hệ thống và nhật ký Audit.
              </span>
            </div>
          )}
          <Input
            label="Lý do thay đổi"
            value={roleReason}
            onChange={(e) => setRoleReason(e.target.value)}
            placeholder="VD: Chuyển bộ phận vận hành..."
          />
        </div>
      </Modal>

      {/* Modal Lịch sử đăng nhập */}
      <Modal
        isOpen={Boolean(historyTarget)}
        onClose={() => setHistoryTarget(null)}
        title={`Lịch sử đăng nhập: ${historyTarget?.fullName ?? ""} (${historyTarget?.email ?? ""})`}
        description="Ghi nhận thời gian thực mọi lượt đăng nhập thành công và thất bại gần nhất (tối đa 50 lượt)."
        size="lg"
        footer={
          <div className="flex items-center justify-between w-full">
            <Button
              variant="outline"
              size="sm"
              leftIcon={<RefreshCw className={`h-3.5 w-3.5 ${historyFetching ? "animate-spin" : ""}`} />}
              disabled={historyFetching}
              onClick={() => void refetchHistory()}
            >
              Cập nhật ngay
            </Button>
            <Button variant="outline" size="sm" onClick={() => setHistoryTarget(null)}>
              Đóng
            </Button>
          </div>
        }
      >
        {historyLoading ? (
          <Skeleton className="h-24 rounded-lg" />
        ) : historyItems.length === 0 ? (
          <p className="text-sm text-muted py-6 text-center">
            Chưa có lượt đăng nhập nào được ghi nhận cho tài khoản này.
          </p>
        ) : (
          <div className="space-y-3">
            <div className="flex flex-wrap items-center gap-2 text-xs">
              <Badge variant="outline" size="sm">
                Tổng {historyItems.length} lượt gần nhất
              </Badge>
              <Badge variant="verified" size="sm">
                Thành công: {historySuccessCount}
              </Badge>
              {historyFailedCount > 0 && (
                <Badge variant="danger" size="sm">
                  Thất bại: {historyFailedCount}
                </Badge>
              )}
            </div>

            <div className="overflow-x-auto max-h-[420px] overflow-y-auto rounded-lg border border-border">
              <table className="w-full text-left text-xs">
                <thead className="border-b border-border bg-slate-50 text-muted uppercase sticky top-0">
                  <tr>
                    <th className="px-3 py-2.5">Thời gian</th>
                    <th className="px-3 py-2.5">Trạng thái</th>
                    <th className="px-3 py-2.5">Thiết bị / Trình duyệt</th>
                    <th className="px-3 py-2.5">Địa chỉ IP</th>
                    <th className="px-3 py-2.5">Ghi chú / Lý do</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-border">
                  {historyItems.map((item) => {
                    const statusInfo = formatLoginStatus(item.status);
                    const deviceSummary = parseUserAgentSummary(item.userAgent);
                    const reasonText = translateLoginFailureReason(item.failureReason);
                    return (
                      <tr key={item.id} className="hover:bg-slate-50/70">
                        <td className="px-3 py-2.5 whitespace-nowrap font-medium text-foreground">
                          {formatDateTime(item.createdAt, true)}
                        </td>
                        <td className="px-3 py-2.5 whitespace-nowrap">
                          <Badge variant={statusInfo.variant} size="sm">
                            {statusInfo.label}
                          </Badge>
                        </td>
                        <td className="px-3 py-2.5 text-muted" title={item.userAgent || ""}>
                          <span className="inline-flex items-center gap-1.5 whitespace-nowrap">
                            <Monitor className="h-3.5 w-3.5 text-muted shrink-0" />
                            {deviceSummary}
                          </span>
                        </td>
                        <td className="px-3 py-2.5 font-mono text-muted whitespace-nowrap">
                          {formatIpAddress(item.ipAddress)}
                        </td>
                        <td className="px-3 py-2.5 text-muted">
                          <span className="block max-w-[220px] truncate" title={reasonText}>
                            {reasonText}
                          </span>
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          </div>
        )}
      </Modal>

      {/* Modal Xác nhận cấp lại mật khẩu */}
      <Modal
        isOpen={Boolean(resetPwTarget)}
        onClose={() => setResetPwTarget(null)}
        title="Xác nhận cấp lại mật khẩu"
        footer={
          <>
            <Button variant="outline" size="sm" onClick={() => setResetPwTarget(null)}>
              Hủy
            </Button>
            <Button
              variant="primary"
              size="sm"
              isLoading={resetPwMutation.isPending}
              onClick={() => {
                if (!resetPwTarget) return;
                const targetId = resetPwTarget.id;
                setResetPwTarget(null);
                resetPwMutation.mutate(targetId);
              }}
            >
              Xác nhận cấp lại
            </Button>
          </>
        }
      >
        <p className="text-sm text-muted">
          Bạn có chắc muốn cấp lại mật khẩu tạm thời cho tài khoản{" "}
          <strong className="text-foreground">{resetPwTarget?.email}</strong>? Phiên đăng nhập hiện tại của người dùng sẽ bị thu hồi và yêu cầu đổi mật khẩu ở lần đăng nhập kế tiếp.
        </p>
      </Modal>

      {/* Modal Hiển thị mật khẩu tạm */}
      <Modal
        isOpen={Boolean(tempPasswordInfo)}
        onClose={() => setTempPasswordInfo(null)}
        title="Thông tin mật khẩu tạm thời"
        footer={
          <div className="flex items-center justify-between w-full gap-2">
            {tempPasswordInfo && (
              <Button
                variant="outline"
                size="sm"
                leftIcon={<Copy className="h-3.5 w-3.5" />}
                onClick={() =>
                  void handleCopy(
                    `Email: ${tempPasswordInfo.email}\nMật khẩu tạm: ${tempPasswordInfo.password}`,
                    "thông tin đăng nhập"
                  )
                }
              >
                Sao chép tất cả
              </Button>
            )}
            <Button variant="primary" size="sm" onClick={() => setTempPasswordInfo(null)}>
              Đã lưu lại
            </Button>
          </div>
        }
      >
        {tempPasswordInfo && (
          <div className="space-y-3 text-sm">
            <p className="text-muted">
              {tempPasswordInfo.emailSent
                ? "Mật khẩu tạm thời đã được gửi về email người dùng. Bạn cũng có thể sao chép bên dưới:"
                : "SMTP chưa gửi được mail; vui lòng gửi mật khẩu tạm thời bên dưới cho người dùng:"}
            </p>
            <div className="rounded-lg border border-border bg-surface p-3.5 space-y-2">
              <div className="flex items-center justify-between gap-2">
                <div>
                  <span className="text-muted">Email: </span>
                  <strong className="text-foreground">{tempPasswordInfo.email}</strong>
                </div>
                <Button
                  variant="ghost"
                  size="sm"
                  onClick={() => void handleCopy(tempPasswordInfo.email, "email")}
                >
                  <Copy className="h-3.5 w-3.5" />
                </Button>
              </div>
              <div className="flex items-center justify-between gap-2">
                <div>
                  <span className="text-muted">Mật khẩu tạm: </span>
                  <code className="font-mono font-bold text-primary">{tempPasswordInfo.password}</code>
                </div>
                <Button
                  variant="ghost"
                  size="sm"
                  onClick={() => void handleCopy(tempPasswordInfo.password, "mật khẩu tạm")}
                >
                  <Copy className="h-3.5 w-3.5" />
                </Button>
              </div>
            </div>
          </div>
        )}
      </Modal>
    </div>
  );
}
