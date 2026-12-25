import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { Mail, Phone, Lock, Unlock, AlertCircle, Eye } from "lucide-react";
import { toast } from "sonner";
import { Button } from "@/components/common/Button";
import { Modal } from "@/components/common/Modal";
import { Card, CardHeader, CardTitle, CardContent } from "@/components/common/Card";
import { contactApi, type ContactResponse, type CreateContactRequestRequest } from "@/api/endpoints/contact.api";

interface ContactAccessSectionProps {
  candidateId: string;
  jobId?: string;
  hasApplied?: boolean;
  initialContactStatus: "locked" | "unlocked" | "pending";
  initialEmail?: string | null;
  initialPhone?: string | null;
}

export function ContactAccessSection({
  candidateId,
  jobId,
  hasApplied = false,
  initialContactStatus,
  initialEmail,
  initialPhone,
}: ContactAccessSectionProps) {
  const queryClient = useQueryClient();
  const [statusOverride, setStatusOverride] = useState<"locked" | "unlocked" | "pending" | null>(null);
  const [showRequestModal, setShowRequestModal] = useState(false);
  const [showContactModal, setShowContactModal] = useState(false);
  const [contactData, setContactData] = useState<ContactResponse | null>(
    initialEmail || initialPhone
      ? { email: initialEmail || "", phone: initialPhone || "" }
      : null
  );
  const [requestReason, setRequestReason] = useState("");

  const effectiveStatus = statusOverride ?? initialContactStatus;

  const requestMutation = useMutation({
    mutationFn: (data: CreateContactRequestRequest) => contactApi.createContactRequest(candidateId, data),
    onSuccess: () => {
      toast.success("Đã gửi yêu cầu mở liên hệ tới Cán bộ vận hành.");
      setStatusOverride("pending");
      queryClient.invalidateQueries({ queryKey: ["hr", "candidate-detail", candidateId] });
      queryClient.invalidateQueries({ queryKey: ["candidate", candidateId] });
      setShowRequestModal(false);
      setRequestReason("");
    },
    onError: (err: unknown) => {
      const e = err as { response?: { data?: { message?: string } }; message?: string };
      const msg = e?.response?.data?.message || e?.message || "Không thể gửi yêu cầu mở liên hệ.";
      if (msg.toLowerCase().includes("chờ duyệt")) {
        setStatusOverride("pending");
        setShowRequestModal(false);
        toast.info(msg);
      } else if (msg.toLowerCase().includes("đã được duyệt")) {
        setStatusOverride("unlocked");
        setShowRequestModal(false);
        toast.info(msg);
      } else {
        toast.error(msg);
      }
    },
  });

  const viewContactMutation = useMutation({
    mutationFn: () => contactApi.getContact(candidateId),
    onSuccess: (res) => {
      setContactData(res.data);
      setStatusOverride("unlocked");
      setShowContactModal(true);
      toast.success("Đã mở thông tin liên hệ ứng viên.");
    },
    onError: (err: unknown) => {
      const e = err as { response?: { status?: number; data?: { message?: string } }; message?: string };
      if (e?.response?.status === 403) {
        setStatusOverride("locked");
        toast.info("Thông tin liên hệ đang bị khóa. Vui lòng gửi yêu cầu mở liên hệ.");
        setShowRequestModal(true);
      } else {
        toast.error(e?.response?.data?.message || e?.message || "Không thể tải thông tin liên hệ.");
      }
    },
  });

  const handleRequestAccess = () => {
    if (hasApplied || effectiveStatus === "unlocked") {
      viewContactMutation.mutate();
    } else {
      setShowRequestModal(true);
    }
  };

  return (
    <Card>
      <CardHeader>
        <CardTitle className="flex items-center gap-2 text-base">
          <Mail className="h-4 w-4 text-primary" />
          Thông tin liên hệ (PII)
        </CardTitle>
      </CardHeader>
      <CardContent className="space-y-4">
        {effectiveStatus === "unlocked" && contactData && (
          <div className="space-y-2.5 p-3.5 bg-slate-50 rounded-xl border border-slate-200/70">
            <div className="flex items-center justify-between gap-2">
              <div className="space-y-1.5 min-w-0">
                <div className="flex items-center gap-2">
                  <Mail className="h-4 w-4 text-primary shrink-0" />
                  <span className="text-sm font-medium break-all">{contactData.email || "Chưa cập nhật"}</span>
                </div>
                <div className="flex items-center gap-2">
                  <Phone className="h-4 w-4 text-primary shrink-0" />
                  <span className="text-sm font-medium">{contactData.phone || "Chưa cập nhật"}</span>
                </div>
              </div>
              <Button
                variant="outline"
                size="sm"
                onClick={() => viewContactMutation.mutate()}
                isLoading={viewContactMutation.isPending}
                leftIcon={<Eye className="h-3.5 w-3.5" />}
              >
                Làm mới
              </Button>
            </div>
          </div>
        )}

        {effectiveStatus === "unlocked" && !contactData && (
          <div className="flex flex-wrap items-center gap-3 p-3.5 bg-emerald-50/70 rounded-xl border border-emerald-200/70">
            <Unlock className="h-5 w-5 text-emerald-600 shrink-0" />
            <div className="flex-1 min-w-[200px]">
              <p className="text-sm font-medium text-foreground">Đã được phép xem liên hệ</p>
              <p className="text-xs text-muted">
                Nhấn Xem liên hệ để hiển thị Email/SĐT (hệ thống sẽ ghi nhật ký truy cập).
              </p>
            </div>
            <Button
              variant="primary"
              size="sm"
              onClick={() => viewContactMutation.mutate()}
              isLoading={viewContactMutation.isPending}
              leftIcon={<Eye className="h-3.5 w-3.5" />}
            >
              Xem liên hệ
            </Button>
          </div>
        )}

        {effectiveStatus === "locked" && (
          <div className="flex flex-wrap items-center gap-3 p-3.5 bg-slate-50 rounded-xl border border-slate-200/70">
            <Lock className="h-5 w-5 text-muted shrink-0" />
            <div className="flex-1 min-w-[200px]">
              <p className="text-sm font-medium text-foreground">Liên hệ đã ẩn</p>
              <p className="text-xs text-muted">
                {hasApplied
                  ? "Ứng viên đã ứng tuyển. Nhấn Xem liên hệ để hiển thị."
                  : "Ứng viên chưa ứng tuyển công ty bạn. Gửi yêu cầu để Cán bộ vận hành phê duyệt mở liên hệ."}
              </p>
            </div>
            <div className="flex items-center gap-2">
              {!hasApplied && (
                <Button
                  variant="outline"
                  size="sm"
                  onClick={() => viewContactMutation.mutate()}
                  isLoading={viewContactMutation.isPending}
                  leftIcon={<Eye className="h-3.5 w-3.5" />}
                >
                  Xem liên hệ
                </Button>
              )}
              <Button
                variant="primary"
                size="sm"
                onClick={handleRequestAccess}
                isLoading={requestMutation.isPending || viewContactMutation.isPending}
                leftIcon={hasApplied ? <Eye className="h-3.5 w-3.5" /> : <Unlock className="h-3.5 w-3.5" />}
              >
                {hasApplied ? "Xem liên hệ" : "Yêu cầu mở liên hệ"}
              </Button>
            </div>
          </div>
        )}

        {effectiveStatus === "pending" && (
          <div className="flex flex-wrap items-center justify-between gap-3 p-3.5 bg-amber-50 rounded-xl border border-amber-200/70">
            <div className="flex items-center gap-3">
              <AlertCircle className="h-5 w-5 text-amber-600 shrink-0" />
              <div>
                <p className="text-sm font-medium text-amber-900">Yêu cầu mở liên hệ đang chờ duyệt</p>
                <p className="text-xs text-amber-700">Cán bộ vận hành sẽ xem xét và thông báo ngay khi phê duyệt.</p>
              </div>
            </div>
            <Button
              variant="outline"
              size="sm"
              onClick={() => viewContactMutation.mutate()}
              isLoading={viewContactMutation.isPending}
              leftIcon={<Eye className="h-3.5 w-3.5" />}
            >
              Kiểm tra mở khóa
            </Button>
          </div>
        )}

        {/* Request Access Modal */}
        <Modal isOpen={showRequestModal} onClose={() => setShowRequestModal(false)} title="Yêu cầu mở liên hệ" size="md">
          <div className="space-y-4">
            <p className="text-sm text-muted">Nhập lý do cần xem Email / Số điện thoại của ứng viên để Cán bộ vận hành xét duyệt:</p>
            <textarea
              value={requestReason}
              onChange={(e) => setRequestReason(e.target.value)}
              placeholder="Ví dụ: Ứng viên phù hợp vị trí Java Backend, cần liên hệ mời phỏng vấn trực tiếp..."
              rows={3}
              className="w-full rounded-lg border border-border bg-surface px-3 py-2 text-sm text-foreground placeholder:text-muted transition-colors outline-none focus:border-primary focus:ring-2 focus:ring-primary/20 resize-none"
            />
            <div className="flex justify-end gap-2">
              <Button variant="outline" onClick={() => setShowRequestModal(false)}>Hủy</Button>
              <Button
                variant="primary"
                onClick={() =>
                  requestMutation.mutate({
                    jobId: jobId || undefined,
                    reason: requestReason.trim(),
                  })
                }
                isLoading={requestMutation.isPending}
                disabled={!requestReason.trim()}
              >
                <Mail className="h-3.5 w-3.5" /> Gửi yêu cầu
              </Button>
            </div>
          </div>
        </Modal>

        {/* View Contact Modal */}
        <Modal isOpen={showContactModal} onClose={() => setShowContactModal(false)} title="Thông tin liên hệ ứng viên" size="md">
          {contactData && (
            <div className="space-y-3">
              <div className="flex items-center gap-3 p-3 bg-slate-50 rounded-lg">
                <Mail className="h-5 w-5 text-primary shrink-0" />
                <div className="min-w-0">
                  <p className="text-xs text-muted">Email</p>
                  <p className="text-sm font-medium break-all">{contactData.email || "Chưa cập nhật"}</p>
                </div>
              </div>
              <div className="flex items-center gap-3 p-3 bg-slate-50 rounded-lg">
                <Phone className="h-5 w-5 text-primary shrink-0" />
                <div>
                  <p className="text-xs text-muted">Số điện thoại</p>
                  <p className="text-sm font-medium">{contactData.phone || "Chưa cập nhật"}</p>
                </div>
              </div>
            </div>
          )}
        </Modal>
      </CardContent>
    </Card>
  );
}
