import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { GraduationCap, RefreshCw } from "lucide-react";
import { toast } from "sonner";
import {
  learningApi,
  type StaffUpskillingFilterParams,
  type UpskillingCandidateItem,
} from "../../api/endpoints/learning.api";
import { UpskillingSummaryCards } from "../../features/learning/components/staff/UpskillingSummaryCards";
import { TopMissingSkillsChart } from "../../features/learning/components/staff/TopMissingSkillsChart";
import { UpskillingFilterBar } from "../../features/learning/components/staff/UpskillingFilterBar";
import { UpskillingTable } from "../../features/learning/components/staff/UpskillingTable";
import { CandidateLearningPathDrawer } from "../../features/learning/components/staff/CandidateLearningPathDrawer";
import { ListErrorState } from "../../components/feedback/ListErrorState";
import { shouldToastInCatch } from "@/utils/jobSafety";

const DEFAULT_FILTERS: StaffUpskillingFilterParams = {
  classCode: "",
  courseName: "",
  status: "",
  skillId: "",
  page: 0,
  size: 10,
};

export function StaffUpskillingPage() {
  const [filters, setFilters] = useState<StaffUpskillingFilterParams>(DEFAULT_FILTERS);
  const [selectedCandidate, setSelectedCandidate] =
    useState<UpskillingCandidateItem | null>(null);
  const [isExporting, setIsExporting] = useState(false);

  const cleanParams: StaffUpskillingFilterParams = {
    ...(filters.classCode ? { classCode: filters.classCode } : {}),
    ...(filters.courseName?.trim() ? { courseName: filters.courseName.trim() } : {}),
    ...(filters.status ? { status: filters.status } : {}),
    ...(filters.skillId ? { skillId: filters.skillId } : {}),
    page: filters.page ?? 0,
    size: filters.size ?? 10,
  };

  const summaryQuery = useQuery({
    queryKey: ["staff", "upskilling", "summary"],
    queryFn: async () => {
      const res = await learningApi.getStaffUpskillingSummary();
      return res.data;
    },
  });

  const listQuery = useQuery({
    queryKey: ["staff", "upskilling", "list", cleanParams],
    queryFn: async () => {
      const res = await learningApi.getStaffUpskillingList(cleanParams);
      const data = res.data;
      if (Array.isArray(data)) {
        return data;
      }
      return Array.isArray(data?.items) ? data.items : [];
    },
  });

  const handleExportExcel = async () => {
    try {
      setIsExporting(true);
      const exportParams: StaffUpskillingFilterParams = {
        ...(filters.classCode ? { classCode: filters.classCode } : {}),
        ...(filters.courseName?.trim() ? { courseName: filters.courseName.trim() } : {}),
        ...(filters.status ? { status: filters.status } : {}),
        ...(filters.skillId ? { skillId: filters.skillId } : {}),
      };
      const res = await learningApi.exportStaffUpskillingExcel(exportParams);
      const blob = res.data;
      if (!(blob instanceof Blob)) {
        toast.error("Định dạng tệp Excel trả về không hợp lệ.");
        return;
      }

      if (blob.type === "application/json" || blob.type.includes("json")) {
        const text = await blob.text();
        try {
          const errJson = JSON.parse(text);
          toast.error(errJson.message || "Không thể xuất tệp Excel.");
        } catch (_catchErr) {
          if (shouldToastInCatch(_catchErr)) {
            toast.error("Không thể xuất tệp Excel.");
          }
        }
        return;
      }

      const url = window.URL.createObjectURL(blob);
      const a = document.createElement("a");
      a.href = url;
      const now = new Date();
      const pad = (n: number) => String(n).padStart(2, "0");
      const dateStr = `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`;
      a.download = `bao-cao-dao-tao-bo-sung-${dateStr}.xlsx`;
      document.body.appendChild(a);
      a.click();
      a.remove();
      window.URL.revokeObjectURL(url);
      toast.success("Xuất tệp Excel báo cáo đào tạo bổ sung thành công!");
    } catch (_catchErr) {
      if (shouldToastInCatch(_catchErr)) {
        toast.error("Không thể xuất tệp Excel. Vui lòng thử lại sau.");
      }
    } finally {
      setIsExporting(false);
    }
  };

  const handleRefresh = () => {
    summaryQuery.refetch();
    listQuery.refetch();
  };

  return (
    <div className="w-full space-y-4">
      {/* Header */}
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-border pb-3">
        <div className="flex items-center gap-2.5">
          <div className="p-2 rounded-xl bg-blue-600 text-white shadow-sm">
            <GraduationCap className="w-5 h-5" />
          </div>
          <div>
            <h1 className="text-xl font-bold text-slate-900">
              Đào tạo bổ sung
            </h1>
            <p className="text-xs text-slate-500">
              Theo dõi tiến độ học bổ sung của học viên theo lớp, khoá và các kỹ năng còn thiếu
            </p>
          </div>
        </div>

        <button
          type="button"
          onClick={handleRefresh}
          disabled={summaryQuery.isFetching || listQuery.isFetching}
          className="inline-flex items-center gap-2 px-3.5 py-2 rounded-lg border border-slate-300 bg-white hover:bg-slate-50 text-sm font-medium text-slate-700 shadow-sm transition-colors disabled:opacity-60"
        >
          <RefreshCw
            className={`w-4 h-4 ${
              summaryQuery.isFetching || listQuery.isFetching ? "animate-spin" : ""
            }`}
          />
          Làm mới
        </button>
      </div>

      {/* Thẻ số tổng */}
      {summaryQuery.isError ? (
        <ListErrorState
          title="Không thể tải thống kê đào tạo bổ sung"
          message="Vui lòng thử lại để xem số liệu tổng hợp và top kỹ năng thiếu."
          onRetry={() => void summaryQuery.refetch()}
          isRetrying={summaryQuery.isFetching}
        />
      ) : (
        <>
          <UpskillingSummaryCards
            summary={summaryQuery.data}
            isLoading={summaryQuery.isLoading}
          />

          {/* Biểu đồ cột Top 5 kỹ năng thiếu */}
          <TopMissingSkillsChart
            skills={summaryQuery.data?.topMissingSkills || []}
            selectedSkillId={filters.skillId}
            onSelectSkill={(skillId) =>
              setFilters((prev) => ({ ...prev, skillId, page: 0 }))
            }
            isLoading={summaryQuery.isLoading}
          />
        </>
      )}

      {/* Bộ lọc & Nút Xuất Excel */}
      <UpskillingFilterBar
        filters={filters}
        onChangeFilters={setFilters}
        onReset={() => setFilters(DEFAULT_FILTERS)}
        onExportExcel={handleExportExcel}
        isExporting={isExporting}
      />

      {/* Bảng danh sách */}
      {listQuery.isError ? (
        <ListErrorState
          title="Không thể tải danh sách học viên đào tạo bổ sung"
          message="Đã xảy ra lỗi khi tải bảng dữ liệu. Vui lòng thử lại."
          onRetry={() => void listQuery.refetch()}
          isRetrying={listQuery.isFetching}
        />
      ) : (
        <UpskillingTable
          items={listQuery.data || []}
          isLoading={listQuery.isLoading}
          page={filters.page ?? 0}
          pageSize={filters.size ?? 10}
          onPageChange={(nextPage) =>
            setFilters((prev) => ({ ...prev, page: nextPage }))
          }
          onSelectCandidate={setSelectedCandidate}
        />
      )}

      {/* Drawer xem chi tiết lộ trình của ứng viên */}
      <CandidateLearningPathDrawer
        candidate={selectedCandidate}
        onClose={() => setSelectedCandidate(null)}
      />
    </div>
  );
}

export default StaffUpskillingPage;
