import { useEffect, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  History,
  KeyRound,
  Lock,
  Plus,
  RefreshCw,
  Search,
  Shield,
  Unlock,
  Users,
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

const ROLE_OPTIONS: { value: "" | AdminUserRole; label: string }[] = [
  { value: "", label: "Tất cả vai trò" },
  { value: "CANDIDATE", label: "Ứng viên (CANDIDATE)" },
  { value: "HR", label: "Nhà tuyển dụng (HR)" },
  { value: "MENTOR", label: "Mentor" },
  { value: "STAFF", label: "Giáo vụ (STAFF)" },
  { value: "ADMIN", label: "Quản trị (ADMIN)" },
];

const ROLE_BADGE_VARIANT: Record<
  AdminUserRole,
  "default" | "primary" | "verified" | "self" | "warning" | "danger"
> = {
  CANDIDATE: "self",
  HR: "warning",
  MENTOR: "verified",
  STAFF: "default",
  ADMIN: "primary",
};

function formatDateTime(iso: string | null | undefined) {
  if (!iso) return "—";
  return new Date(iso).toLocaleString("vi-VN", {
    hour: "2-digit",
    minute: "2-digit",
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

  const { data: historyRes, isLoading: historyLoading } = useQuery({
    queryKey: ["adminUserLoginHistory", historyTarget?.id],
    enabled: Boolean(historyTarget?.id),
    queryFn: () => adminUsersApi.getLoginHistory(historyTarget!.id),
  });

  const createMutation = useMutation({
    mutationFn: () => adminUsersApi.createInternalUser(createForm),
    onSuccess: (res) => {
      toast.success("Đã tạo tài khoản nội bộ thành công");
      queryClient.invalidateQueries({ queryKey: ["adminUsers"] });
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
    onError: (err: any) => {
      toast.error(err?.response?.data?.message || "Không thể tạo tài khoản");
    },
  });

  const lockMutation = useMutation({
    mutationFn: () => adminUsersApi.lockUser(lockingUser!.id, lockReason.trim()),
    onSuccess: () => {
      toast.success("Đã khóa tài khoản và thu hồi phiên đăng nhập");
      queryClient.invalidateQueries({ queryKey: ["adminUsers"] });
      setLockingUser(null);
      setLockReason("");
    },
    onError: (err: any) => {
      toast.error(err?.response?.data?.message || "Không thể khóa tài khoản");
    },
  });

  const unlockMutation = useMutation({
    mutationFn: (id: string) => adminUsersApi.unlockUser(id),
    onSuccess: () => {
      toast.success("Đã mở khóa tài khoản");
      queryClient.invalidateQueries({ queryKey: ["adminUsers"] });
    },
    onError: (err: any) => {
      toast.error(err?.response?.data?.message || "Không thể mở khóa tài khoản");
    },
  });

  const resetPwMutation = useMutation({
    mutationFn: (id: string) => adminUsersApi.resetPassword(id),
    onSuccess: (res) => {
      toast.success("Đã cấp lại mật khẩu tạm thời");
      queryClient.invalidateQueries({ queryKey: ["adminUsers"] });
      if (res.data.temporaryPassword) {
        setTempPasswordInfo({
          email: res.data.email,
          password: res.data.temporaryPassword,
          emailSent: Boolean(res.data.emailSent),
        });
      }
    },
    onError: (err: any) => {
      toast.error(err?.response?.data?.message || "Không thể cấp lại mật khẩu");
    },
  });

  const changeRoleMutation = useMutation({
    mutationFn: () =>
      adminUsersApi.changeRole(roleTarget!.id, newRole, roleReason.trim() || undefined),
    onSuccess: () => {
      toast.success("Đã cập nhật vai trò người dùng");
      queryClient.invalidateQueries({ queryKey: ["adminUsers"] });
      setRoleTarget(null);
      setRoleReason("");
    },
    onError: (err: any) => {
      toast.error(err?.response?.data?.message || "Không thể đổi vai trò");
    },
  });

  const pageData = data?.data;
  const users = pageData?.content ?? [];
  const totalPages = pageData?.totalPages ?? 0;

  return (
    <div className="space-y-6 pb-12">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold text-foreground flex items-center gap-2">
            <Users className="h-6 w-6 text-primary shrink-0" />
            Quản lý Tài khoản &amp; Phân quyền
          </h1>
          <p className="text-sm text-muted mt-1">
            Quản lý toàn bộ tài khoản người dùng, cấp tài khoản nội bộ, khóa/mở khóa và thu hồi phiên đăng nhập tức thời.
          </p>
        </div>
        <div className="flex items-center gap-2">
          <Button
            variant="outline"
            size="sm"
            leftIcon={<RefreshCw className="h-4 w-4" />}
            onClick={() => refetch()}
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

      {/* Filters */}
      <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-3">
        <div className="flex flex-wrap gap-2">
          {ROLE_OPTIONS.map((opt) => (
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
            </button>
          ))}
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <select
            value={statusFilter}
            onChange={(e) => {
              setStatusFilter(e.target.value as "" | AdminUserStatus);
              setPage(0);
            }}
            className="rounded-lg border border-border bg-surface px-3 py-1.5 text-xs text-foreground outline-none focus:border-primary"
          >
            <option value="">Tất cả trạng thái</option>
            <option value="ACTIVE">Đang hoạt động (ACTIVE)</option>
            <option value="LOCKED">Đã khóa (LOCKED)</option>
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
        </div>
      </div>

      <Card>
        <CardHeader>
          <CardTitle className="text-base">
            Danh sách tài khoản ({pageData?.totalElements ?? users.length})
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
                    return (
                      <tr key={u.id} className="hover:bg-slate-50/70 transition-colors">
                        <td className="px-3 py-3 font-medium text-foreground">
                          <span className="block max-w-[180px] truncate" title={u.fullName}>
                            {u.fullName}
                          </span>
                        </td>
                        <td className="px-3 py-3 text-muted">
                          <span className="block max-w-[210px] truncate" title={u.email}>
                            {u.email}
                          </span>
                        </td>
                        <td className="px-3 py-3">
                          <Badge variant={ROLE_BADGE_VARIANT[u.role]} size="sm">
                            {u.role}
                          </Badge>
                        </td>
                        <td className="px-3 py-3">
                          <Badge
                            variant={u.status === "ACTIVE" ? "verified" : "danger"}
                            size="sm"
                            title={u.lockedReason || undefined}
                          >
                            {u.status === "ACTIVE" ? "Hoạt động" : "Đã khóa"}
                          </Badge>
                        </td>
                        <td className="px-3 py-3 text-xs text-muted">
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
        description="Cấp tài khoản STAFF, MENTOR hoặc ADMIN và gửi mật khẩu tạm qua email."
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
              <option value="STAFF">STAFF (Cán bộ vận hành / Giáo vụ)</option>
              <option value="MENTOR">MENTOR (Giảng viên / Cố vấn)</option>
              <option value="ADMIN">ADMIN (Quản trị hệ thống)</option>
            </select>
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
        description="Sau khi đổi vai trò, người dùng cần đăng nhập lại để nhận quyền mới."
        footer={
          <>
            <Button variant="outline" size="sm" onClick={() => setRoleTarget(null)}>
              Hủy
            </Button>
            <Button
              variant="primary"
              size="sm"
              isLoading={changeRoleMutation.isPending}
              onClick={() => changeRoleMutation.mutate()}
            >
              Lưu thay đổi
            </Button>
          </>
        }
      >
        <div className="space-y-3">
          <div>
            <label className="block text-xs font-semibold text-foreground mb-1">Vai trò mới *</label>
            <select
              value={newRole}
              onChange={(e) => setNewRole(e.target.value as AdminUserRole)}
              className="w-full rounded-lg border border-border bg-surface px-3 py-2 text-xs text-foreground outline-none focus:border-primary"
            >
              <option value="CANDIDATE">CANDIDATE</option>
              <option value="HR">HR</option>
              <option value="MENTOR">MENTOR</option>
              <option value="STAFF">STAFF</option>
              <option value="ADMIN">ADMIN</option>
            </select>
          </div>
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
        title={`Lịch sử đăng nhập: ${historyTarget?.email ?? ""}`}
        size="lg"
        footer={
          <Button variant="outline" size="sm" onClick={() => setHistoryTarget(null)}>
            Đóng
          </Button>
        }
      >
        {historyLoading ? (
          <Skeleton className="h-24 rounded-lg" />
        ) : (historyRes?.data ?? []).length === 0 ? (
          <p className="text-sm text-muted py-4 text-center">Chưa có lịch sử đăng nhập.</p>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs">
              <thead className="border-b border-border text-muted uppercase">
                <tr>
                  <th className="px-2 py-2">Thời gian</th>
                  <th className="px-2 py-2">Trạng thái</th>
                  <th className="px-2 py-2">IP</th>
                  <th className="px-2 py-2">Lý do</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-border">
                {(historyRes?.data ?? []).map((item) => (
                  <tr key={item.id}>
                    <td className="px-2 py-2">{formatDateTime(item.createdAt)}</td>
                    <td className="px-2 py-2">
                      <Badge
                        variant={item.status === "SUCCESS" ? "verified" : "danger"}
                        size="sm"
                      >
                        {item.status}
                      </Badge>
                    </td>
                    <td className="px-2 py-2 font-mono">{item.ipAddress || "—"}</td>
                    <td className="px-2 py-2 text-muted">
                      <span className="block max-w-[200px] truncate" title={item.failureReason || ""}>
                        {item.failureReason || "—"}
                      </span>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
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
          <strong className="text-foreground">{resetPwTarget?.email}</strong>? Phiên đăng nhập hiện tại của người dùng sẽ bị thu hồi.
        </p>
      </Modal>

      {/* Modal Hiển thị mật khẩu tạm */}
      <Modal
        isOpen={Boolean(tempPasswordInfo)}
        onClose={() => setTempPasswordInfo(null)}
        title="Thông tin mật khẩu tạm thời"
        footer={
          <Button variant="primary" size="sm" onClick={() => setTempPasswordInfo(null)}>
            Đã lưu lại
          </Button>
        }
      >
        {tempPasswordInfo && (
          <div className="space-y-3 text-sm">
            <p className="text-muted">
              {tempPasswordInfo.emailSent
                ? "Mật khẩu tạm thời đã được gửi về email người dùng. Bạn cũng có thể sao chép bên dưới:"
                : "SMTP chưa gửi được mail; vui lòng gửi mật khẩu tạm thời bên dưới cho người dùng:"}
            </p>
            <div className="rounded-lg border border-border bg-surface p-3 space-y-1">
              <div>
                <span className="text-muted">Email: </span>
                <strong className="text-foreground">{tempPasswordInfo.email}</strong>
              </div>
              <div>
                <span className="text-muted">Mật khẩu tạm: </span>
                <code className="font-mono font-bold text-primary">{tempPasswordInfo.password}</code>
              </div>
            </div>
          </div>
        )}
      </Modal>
    </div>
  );
}
