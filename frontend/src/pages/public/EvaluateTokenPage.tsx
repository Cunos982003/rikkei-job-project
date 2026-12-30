import { useEffect, useState } from "react";
import { useNavigate, useParams } from "react-router-dom";
import { AlertCircle, Loader2, ShieldAlert } from "lucide-react";
import apiClient, { clearAuthSession } from "../../api/client";
import { authApi } from "../../api/endpoints/auth.api";
import { useAuthStore } from "../../store/useAuthStore";
import { Card, CardContent } from "../../components/common/Card";
import { Button } from "../../components/common/Button";

interface EvaluateLinkResponse {
  evaluationId: string;
  status: string;
  readOnly: boolean;
  internName?: string | null;
  batchName?: string | null;
  accessToken?: string | null;
  mentorId?: string | null;
  mentorEmail?: string | null;
  mentorName?: string | null;
  role?: string | null;
}

export function EvaluateTokenPage() {
  const { token } = useParams<{ token: string }>();
  const navigate = useNavigate();
  const setSession = useAuthStore((s) => s.setSession);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  useEffect(() => {
    let active = true;

    async function resolveLink() {
      if (!token || !token.trim()) {
        if (active) {
          setErrorMsg("Liên kết đánh giá không hợp lệ.");
        }
        return;
      }

      try {
        useAuthStore.setState({ user: null, accessToken: null, isAuthenticated: false });
        clearAuthSession();
        await authApi.logout().catch(() => undefined);
        const res = await apiClient.post<EvaluateLinkResponse>(
          "/evaluate/exchange",
          { token: token.trim() },
          { silentError: true, skipAuthRefresh: true }
        );
        if (!active) return;

        const data = res.data;
        if (!data?.evaluationId || !data?.accessToken || !data?.mentorId) {
          setErrorMsg("Không thể khởi tạo phiên đánh giá cho Mentor. Vui lòng liên hệ cán bộ quản lý thực tập.");
          return;
        }

        setSession(data.accessToken, {
          id: data.mentorId,
          email: data.mentorEmail || "",
          fullName: data.mentorName || data.mentorEmail || "Mentor IOC",
          role: "MENTOR",
        });

        navigate(`/mentor/evaluations/${encodeURIComponent(data.evaluationId)}`, {
          replace: true,
        });
      } catch (err: unknown) {
        if (!active) return;
        let msg = "Liên kết đánh giá không hợp lệ hoặc đã hết hạn.";
        if (err && typeof err === "object" && "response" in err) {
          const response = (err as { response?: { data?: { message?: string } } }).response;
          if (response?.data?.message) {
            msg = response.data.message;
          }
        }
        setErrorMsg(msg);
      }
    }

    void resolveLink();
    return () => {
      active = false;
    };
  }, [token, navigate, setSession]);

  if (errorMsg) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-background p-4">
        <Card className="w-full max-w-md border-rose-200">
          <CardContent className="space-y-4 p-6 text-center">
            <div className="mx-auto flex h-12 w-12 items-center justify-center rounded-full bg-rose-50 text-rose-600">
              <ShieldAlert className="h-6 w-6" />
            </div>
            <h1 className="text-lg font-bold text-foreground">
              Không thể mở phiếu đánh giá
            </h1>
            <p className="text-sm text-muted">{errorMsg}</p>
            <div className="flex items-start gap-2 rounded-lg border border-amber-200 bg-amber-50 p-3 text-left text-xs text-amber-800">
              <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" />
              <span>
                Vui lòng liên hệ cán bộ quản lý thực tập để được cấp lại liên kết đánh giá mới.
              </span>
            </div>
            <Button variant="outline" onClick={() => navigate("/login", { replace: true })}>
              Về trang đăng nhập
            </Button>
          </CardContent>
        </Card>
      </div>
    );
  }

  return (
    <div className="flex min-h-screen items-center justify-center bg-background p-4">
      <div className="flex flex-col items-center gap-3 text-sm text-muted">
        <Loader2 className="h-8 w-8 animate-spin text-primary" />
        <span>Đang xác thực liên kết và mở phiếu đánh giá thực tập sinh...</span>
      </div>
    </div>
  );
}

export default EvaluateTokenPage;
