import { useQuery } from "@tanstack/react-query";
import { Building2, Calendar, Eye } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/common/Card";
import { Badge } from "@/components/common/Badge";
import { Skeleton } from "@/components/feedback/Skeleton";
import { EmptyState } from "@/components/feedback/EmptyState";
import { ListErrorState } from "@/components/feedback/ListErrorState";
import { contactApi, type ContactAccessLog, type ContactAccessVia } from "@/api/endpoints/contact.api";

const VIA_BADGE: Record<ContactAccessVia, { label: string; variant: "default" | "primary" | "verified" }> = {
  APPLICATION: { label: "Ứng tuyển", variant: "verified" },
  APPROVED_REQUEST: { label: "Yêu cầu được duyệt", variant: "primary" },
};

export function CandidateContactAccessLogs() {
  const { data, isLoading, isError, refetch, isFetching } = useQuery({
    queryKey: ["candidate", "contact-access-logs"],
    queryFn: () => contactApi.getMyAccessLogs(),
    staleTime: 30_000,
  });

  const logs: ContactAccessLog[] = data?.data || [];

  if (isLoading) {
    return (
      <Card>
        <CardContent className="p-6 space-y-3">
          <Skeleton className="h-14 w-full" />
          <Skeleton className="h-14 w-full" />
        </CardContent>
      </Card>
    );
  }

  if (isError) {
    return (
      <ListErrorState
        title="Không thể tải nhật ký xem liên hệ"
        message="Vui lòng kiểm tra kết nối máy chủ và thử lại."
        onRetry={() => void refetch()}
        isRetrying={isFetching}
      />
    );
  }

  if (logs.length === 0) {
    return (
      <EmptyState
        icon={<Eye className="h-6 w-6" />}
        title="Chưa có lượt xem thông tin liên hệ"
        description="Chưa có doanh nghiệp nào xem thông tin liên hệ của bạn."
      />
    );
  }

  return (
    <Card>
      <CardHeader>
        <CardTitle className="flex items-center gap-2">
          <Eye className="h-5 w-5" />
          Nhật ký xem thông tin liên hệ
        </CardTitle>
      </CardHeader>
      <CardContent>
        <div className="space-y-3">
          {logs.map((log) => (
            <div key={log.id} className="flex items-center justify-between p-4 bg-slate-50 rounded-lg hover:bg-slate-100 transition-colors">
              <div className="flex items-center gap-4">
                <div className="p-2 bg-white rounded-lg border">
                  <Building2 className="h-5 w-5 text-primary" />
                </div>
                <div>
                  <p className="font-medium text-sm">{log.companyName || log.companyId}</p>
                  <p className="text-xs text-muted">
                    {log.hrName || log.hrEmail
                      ? `HR: ${log.hrName || log.hrEmail} đã xem thông tin liên hệ`
                      : "Doanh nghiệp đã xem thông tin liên hệ"}
                  </p>
                </div>
              </div>
              <div className="flex items-center gap-3 text-sm">
                <Badge variant={VIA_BADGE[log.via].variant}>
                  {VIA_BADGE[log.via].label}
                </Badge>
                <div className="flex items-center gap-1 text-muted">
                  <Calendar className="h-3.5 w-3.5" />
                  <span>{new Date(log.createdAt).toLocaleString("vi-VN")}</span>
                </div>
              </div>
            </div>
          ))}
        </div>
      </CardContent>
    </Card>
  );
}