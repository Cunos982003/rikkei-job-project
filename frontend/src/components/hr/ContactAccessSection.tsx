import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { Mail, Phone, Lock, Unlock, Clock, Eye, EyeOff } from "lucide-react";
import { toast } from "sonner";
import { Button } from "@/components/common/Button";
import { Badge } from "@/components/common/Badge";
import { Modal } from "@/components/common/Modal";
import { Card, CardHeader, CardTitle, CardContent } from "@/components/common/Card";
import { contactApi, type ContactResponse, type CreateContactRequestRequest } from "@/api/endpoints/contact.api";
import { shouldToastInCatch } from "@/utils/jobSafety";

interface ContactAccessSectionProps {
  candidateId: string;
  jobId?: string;
  initialContactStatus: "locked" | "unlocked" | "pending";
  initialEmail?: string | null;
  initialPhone?: string | null;
}

export function ContactAccessSection({
  candidateId,
  jobId,
  initialContactStatus,
  initialEmail,
  initialPhone,
}: ContactAccessSectionProps) {
  const queryClient = useQueryClient();
  const [statusOverride, setStatusOverride] = useState<"locked" | "unlocked" | "pending" | null>(null);
  const [showRequestModal, setShowRequestModal] = useState(false);
  const [revealed, setRevealed] = useState(false);
  const [contactData, setContactData] = useState<ContactResponse | null>(null);
  const [requestReason, setRequestReason] = useState("");

  const effectiveStatus = statusOverride ?? initialContactStatus;
  const resolvedEmail = contactData?.email ?? initialEmail ?? "";
  const resolvedPhone = contactData?.phone ?? initialPhone ?? "";

  const requestMutation = useMutation({
    mutationFn: (data: CreateContactRequestRequest) => contactApi.createContactRequest(candidateId, data),
    onSuccess: () => {
      toast.success("Đã gửi yêu cầu mở liên hệ tới ứng viên. Bạn sẽ nhận được thông báo khi ứng viên phản hồi.");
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
        if (shouldToastInCatch(err)) {
          toast.error(msg);
        }
      }
    },
  });

  const viewContactMutation = useMutation({
    mutationFn: () => contactApi.getContact(candidateId),
    onSuccess: (res) => {
      setContactData(res.data);
      setStatusOverride("unlocked");
      setRevealed(true);
    },
    onError: (err: unknown) => {
      const e = err as { response?: { data?: { message?: string } }; message?: string };
      if (shouldToastInCatch(err)) {
        toast.error(e?.response?.data?.message || e?.message || "Không thể tải thông tin liên hệ.");
      }
    },
  });

  const handleRevealContact = () => {
    viewContactMutation.mutate();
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
        {/* Trạng thái 1: Đã được phép xem liên hệ */}
        {effectiveStatus === "unlocked" && !revealed && (
          <div className="flex flex-wrap items-center justify-between gap-3 p-3.5 bg-emerald-500/10 rounded-xl border border-emerald-500/30">
            <div className="flex items-center gap-3 min-w-[200px] flex-1">
              <Unlock className="h-5 w-5 text-emerald-500 shrink-0" />
              <div>
                <p className="text-sm font-medium text-foreground">Đã được phép xem thông tin liên hệ</p>
                <p className="text-xs text-muted">
                  Nhấn nút bên cạnh để hiển thị Email và Số điện thoại của ứng viên.
                </p>
              </div>
            </div>
            <Button
              variant="primary"
              size="sm"
              onClick={handleRevealContact}
              isLoading={viewContactMutation.isPending}
              leftIcon={<Eye className="h-3.5 w-3.5" />}
            >
              Xem thông tin liên hệ
            </Button>
          </div>
        )}

        {effectiveStatus === "unlocked" && revealed && (
          <div className="space-y-2.5 p-3.5 bg-background/60 rounded-xl border border-border">
            <div className="flex items-start justify-between gap-3">
              <div className="space-y-1.5 min-w-0">
                <div className="flex items-center gap-2">
                  <Mail className="h-4 w-4 text-primary shrink-0" />
                  <span className="text-sm font-medium text-foreground break-all">
                    {resolvedEmail || "Chưa cập nhật"}
                  </span>
                </div>
                <div className="flex items-center gap-2">
                  <Phone className="h-4 w-4 text-primary shrink-0" />
                  <span className="text-sm font-medium text-foreground">
                    {resolvedPhone || "Chưa cập nhật"}
                  </span>
                </div>
              </div>
              <Button
                variant="outline"
                size="sm"
                onClick={() => setRevealed(false)}
                leftIcon={<EyeOff className="h-3.5 w-3.5" />}
              >
                Ẩn
              </Button>
            </div>
          </div>
        )}

        {/* Trạng thái 2: Đang chờ Cán bộ vận hành xét duyệt */}
        {effectiveStatus === "pending" && (
          <div className="flex flex-wrap items-center justify-between gap-3 p-3.5 bg-amber-500/10 rounded-xl border border-amber-500/30">
            <div className="flex items-center gap-3 min-w-[200px] flex-1">
              <Clock className="h-5 w-5 text-amber-500 shrink-0" />
              <div>
                <p className="text-sm font-medium text-foreground">Yêu cầu mở liên hệ đang chờ ứng viên xét duyệt</p>
                <p className="text-xs text-muted">
                  Ứng viên sẽ xem xét và hệ thống sẽ thông báo ngay cho bạn khi ứng viên phản hồi.
                </p>
              </div>
            </div>
            <Badge variant="warning" size="sm">
              Chờ xét duyệt
            </Badge>
          </div>
        )}

        {/* Trạng thái 3: Chưa mở liên hệ */}
        {effectiveStatus === "locked" && (
          <div className="flex flex-wrap items-center justify-between gap-3 p-3.5 bg-background/60 rounded-xl border border-border">
            <div className="flex items-center gap-3 min-w-[200px] flex-1">
              <Lock className="h-5 w-5 text-muted shrink-0" />
              <div>
                <p className="text-sm font-medium text-foreground">Liên hệ đã ẩn</p>
                <p className="text-xs text-muted">
                  Ứng viên chưa ứng tuyển công ty bạn. Gửi yêu cầu để ứng viên xem xét và chấp thuận mở liên hệ.
                </p>
              </div>
            </div>
            <Button
              variant="primary"
              size="sm"
              onClick={() => setShowRequestModal(true)}
              isLoading={requestMutation.isPending}
              leftIcon={<Unlock className="h-3.5 w-3.5" />}
            >
              Yêu cầu mở liên hệ
            </Button>
          </div>
        )}
      </CardContent>

      {/* Request Access Modal */}
      <Modal
        isOpen={showRequestModal}
        onClose={() => setShowRequestModal(false)}
        title="Yêu cầu mở liên hệ"
      >
        <div className="space-y-4">
          <p className="text-sm text-muted">
            Nhập lý do cần xem Email / Số điện thoại để ứng viên xem xét và chấp thuận:
          </p>
          <textarea
            className="w-full p-3 border border-border rounded-lg text-sm bg-background text-foreground placeholder:text-muted outline-none focus:border-primary"
            rows={4}
            placeholder="Ví dụ: Ứng viên phù hợp vị trí Java Backend, công ty muốn mời phỏng vấn vòng kỹ thuật..."
            value={requestReason}
            onChange={(e) => setRequestReason(e.target.value)}
          />
          <div className="flex justify-end gap-2">
            <Button variant="outline" onClick={() => setShowRequestModal(false)}>
              Hủy
            </Button>
            <Button
              variant="primary"
              onClick={() =>
                requestMutation.mutate({
                  reason: requestReason.trim(),
                  jobId: jobId || undefined,
                })
              }
              disabled={!requestReason.trim() || requestMutation.isPending}
              isLoading={requestMutation.isPending}
              leftIcon={<Mail className="h-4 w-4" />}
            >
              Gửi yêu cầu
            </Button>
          </div>
        </div>
      </Modal>
    </Card>
  );
}
