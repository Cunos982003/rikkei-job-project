import { useQuery } from "@tanstack/react-query";
import { AlertOctagon, Award, ShieldCheck, Sliders } from "lucide-react";
import { useNavigate } from "react-router-dom";
import { adminScoreWeightApi, adminSkillApi } from "../../api/endpoints/admin-management.api";
import { evidenceApi } from "../../api/endpoints/evidence.api";
import { Badge } from "../../components/common/Badge";
import { Button } from "../../components/common/Button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "../../components/common/Card";

const DEFAULT_WEIGHT_MAP: Record<string, number> = {
  LMS: 30,
  EXAM: 25,
  INTERNSHIP: 25,
  MENTOR: 20,
};

const WEIGHT_SOURCE_ROWS = [
  {
    source: "LMS",
    label: "1. Rikkei LMS (Kết quả môn học, chuyên cần, BTVN, R-point):",
  },
  {
    source: "EXAM",
    label: "2. Hệ thống Khảo thí (Kết quả thi sát hạch ca thi):",
  },
  {
    source: "INTERNSHIP",
    label: "3. Thực tập IOC (LMS-PM - Task nghiệm thu dự án thực tế):",
  },
  {
    source: "MENTOR",
    label: "4. Đánh giá từ Mentor (Phiếu nhận xét chuyên sâu):",
  },
] as const;

export function AdminSkillsPage() {
  const navigate = useNavigate();

  const { data: skills = [] } = useQuery({
    queryKey: ["admin", "overview", "skills"],
    queryFn: () => adminSkillApi.getAll(false).catch(() => []),
    staleTime: 60_000,
    retry: false,
  });

  const { data: weights = [] } = useQuery({
    queryKey: ["admin", "overview", "score-weights"],
    queryFn: () => adminScoreWeightApi.getAll().catch(() => []),
    staleTime: 60_000,
    retry: false,
  });

  const { data: openReportsTotal = 0 } = useQuery({
    queryKey: ["admin", "overview", "open-reports"],
    queryFn: async () => {
      try {
        const res = await evidenceApi.getEvidenceReports({ status: "OPEN", page: 0, size: 1 });
        return res.data?.pagination?.totalElements ?? res.data?.items?.length ?? 0;
      } catch {
        return 0;
      }
    },
    staleTime: 30_000,
    retry: false,
  });

  const weightBySource: Record<string, number> = { ...DEFAULT_WEIGHT_MAP };
  for (const item of weights) {
    const key = item.source?.toUpperCase();
    if (key) {
      weightBySource[key] = item.weight;
    }
  }

  const skillCount = skills.length > 0 ? skills.length : 20;

  return (
    <div className="space-y-6">
      <div className="pb-4 border-b border-border">
        <h1 className="text-2xl font-bold text-foreground">Quản Trị Hệ Thống &amp; Cấu Hình Trọng Số</h1>
        <p className="text-xs text-muted mt-1">
          Quản trị viên (ADMIN) • Cấu hình trọng số tính điểm, cấp huy hiệu và kiểm tra Audit Log bất biến
        </p>
      </div>

      <div className="grid sm:grid-cols-2 lg:grid-cols-4 gap-4">
        <Card hoverable>
          <CardHeader>
            <Sliders className="h-5 w-5 text-primary mb-2" />
            <CardTitle>Danh mục kỹ năng</CardTitle>
            <CardDescription>{skillCount} kỹ năng chuẩn theo khung năng lực Rikkei</CardDescription>
          </CardHeader>
          <CardContent>
            <Button
              variant="outline"
              size="sm"
              className="w-full"
              onClick={() => navigate("/admin/management?tab=weights")}
            >
              Cấu hình trọng số
            </Button>
          </CardContent>
        </Card>

        <Card hoverable>
          <CardHeader>
            <Award className="h-5 w-5 text-warning mb-2" />
            <CardTitle>Quản lý Huy hiệu</CardTitle>
            <CardDescription>Cấp và thu hồi Badge theo điều kiện kép</CardDescription>
          </CardHeader>
          <CardContent>
            <Button
              variant="outline"
              size="sm"
              className="w-full"
              onClick={() => navigate("/admin/badges")}
            >
              Xem danh sách Badge
            </Button>
          </CardContent>
        </Card>

        <Card hoverable>
          <CardHeader>
            <AlertOctagon className="h-5 w-5 text-danger mb-2" />
            <CardTitle>Báo sai bằng chứng</CardTitle>
            <CardDescription>{openReportsTotal} yêu cầu khiếu nại đang chờ xử lý</CardDescription>
          </CardHeader>
          <CardContent>
            <Button
              variant="outline"
              size="sm"
              className="w-full"
              onClick={() => navigate("/admin/overrides")}
            >
              Hàng chờ xử lý
            </Button>
          </CardContent>
        </Card>

        <Card hoverable>
          <CardHeader>
            <ShieldCheck className="h-5 w-5 text-success mb-2" />
            <CardTitle>Nhật ký Audit Log</CardTitle>
            <CardDescription>Bảng ghi bất biến append-only</CardDescription>
          </CardHeader>
          <CardContent>
            <Button
              variant="outline"
              size="sm"
              className="w-full"
              onClick={() => navigate("/admin/audit-logs")}
            >
              Truy vấn nhật ký
            </Button>
          </CardContent>
        </Card>
      </div>

      <Card>
        <CardHeader>
          <div className="flex flex-wrap items-center justify-between gap-2">
            <CardTitle>Trọng số tính điểm kỹ năng mặc định (Skill Weight Config)</CardTitle>
            <div className="flex items-center gap-2">
              <Badge variant="verified">Đã áp dụng</Badge>
              <Button
                variant="outline"
                size="sm"
                onClick={() => navigate("/admin/management?tab=weights")}
              >
                Chỉnh sửa trọng số
              </Button>
            </div>
          </div>
          <CardDescription>
            Chỉ số kỹ năng (0–100) là trung bình cộng có trọng số của các nguồn bằng chứng đã xác thực
          </CardDescription>
        </CardHeader>
        <CardContent>
          <div className="space-y-3 text-xs">
            {WEIGHT_SOURCE_ROWS.map((row) => (
              <div key={row.source} className="flex justify-between py-2 border-b border-border-subtle">
                <span className="font-medium text-foreground">{row.label}</span>
                <strong className="text-primary">Trọng số {weightBySource[row.source]}%</strong>
              </div>
            ))}
            <div className="flex justify-between py-2 text-muted">
              <span>5. Dữ liệu ứng viên tự khai:</span>
              <span className="italic text-danger">0% (Không cộng điểm chính thức, hiển thị đối chiếu riêng)</span>
            </div>
          </div>
        </CardContent>
      </Card>
    </div>
  );
}
