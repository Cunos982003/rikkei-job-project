import { useNavigate } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import { Card, CardContent } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Skeleton } from "@/components/ui/skeleton";
import { EmptyState } from "@/components/feedback/EmptyState";
import { ListErrorState } from "@/components/feedback/ListErrorState";
import {
  BarChart3,
  AlertTriangle,
  TrendingUp,
  CheckCircle2,
  RefreshCw,
  PenLine,
  Info,
} from "lucide-react";
import { candidateKeys } from "@/api/queryKeys";
import {
  selfAssessmentApi,
  type ComparisonFlag,
  type SkillComparisonItem,
} from "@/api/endpoints/self-assessment.api";

function clampScore(value: number): number {
  return Math.min(100, Math.max(0, value));
}

function normalizeFlag(
  rawFlag: string | undefined,
  measured: number | null,
  self: number | null
): ComparisonFlag {
  if (measured === null || measured === undefined) {
    return "NO_DATA";
  }
  if (rawFlag === "OVER" || rawFlag === "OVERRATED") return "OVER";
  if (rawFlag === "UNDER" || rawFlag === "UNDERRATED") return "UNDER";
  if (rawFlag === "MATCH" || rawFlag === "NORMAL") return "MATCH";
  if (self === null || self === undefined) {
    return "NO_DATA";
  }
  const diff = self - measured;
  if (diff > 15) return "OVER";
  if (diff < -15) return "UNDER";
  return "MATCH";
}

function formatGapText(gap: number | null): string | null {
  if (gap === null || gap === undefined) return null;
  if (gap > 0) return `Chênh lệch +${gap} điểm`;
  if (gap < 0) return `Chênh lệch ${gap} điểm`;
  return "Chênh lệch 0 điểm";
}

export default function SkillComparisonPage() {
  const navigate = useNavigate();

  const {
    data: comparisonData,
    isLoading,
    isError,
    refetch,
    isFetching,
  } = useQuery<SkillComparisonItem[]>({
    queryKey: candidateKeys.selfAssessment.comparison(),
    queryFn: async () => {
      const res = await selfAssessmentApi.getComparison();
      return res.data ?? [];
    },
    staleTime: 30 * 1000,
    retry: false,
  });

  const items = comparisonData ?? [];

  return (
    <div className="container mx-auto py-8 px-4 max-w-4xl space-y-6 animate-in fade-in duration-500">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 border-b pb-4">
        <div className="flex items-center gap-3">
          <div className="bg-red-100 p-2.5 rounded-xl">
            <BarChart3 className="w-6 h-6 text-red-600" />
          </div>
          <div>
            <h1 className="text-2xl font-bold text-foreground">
              So sánh năng lực
            </h1>
            <p className="text-muted text-sm">
              Đối chiếu giữa Tự đánh giá và Kết quả đo lường thực tế.
            </p>
          </div>
        </div>
        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => void refetch()}
            disabled={isFetching}
            className="px-3.5 py-2 border border-border rounded-lg text-sm font-medium text-foreground/90 hover:bg-background/60 flex items-center gap-1.5 transition-colors"
          >
            <RefreshCw
              className={`w-4 h-4 ${isFetching ? "animate-spin" : ""}`}
            />
            Làm mới
          </button>
          <button
            type="button"
            onClick={() => navigate("/profile/self-assessment")}
            className="px-4 py-2 bg-red-600 hover:bg-red-700 text-white rounded-lg text-sm font-medium flex items-center gap-1.5 transition-colors shadow-2xs"
          >
            <PenLine className="w-4 h-4" />
            Tự đánh giá lại
          </button>
        </div>
      </div>

      {isLoading ? (
        <div className="space-y-4">
          <Skeleton className="h-40 w-full rounded-2xl" />
          <Skeleton className="h-40 w-full rounded-2xl" />
        </div>
      ) : isError ? (
        <ListErrorState
          title="Không tải được dữ liệu so sánh năng lực"
          message="Vui lòng kiểm tra kết nối máy chủ rồi thử lại."
          onRetry={() => void refetch()}
          isRetrying={isFetching}
        />
      ) : items.length === 0 ? (
        <EmptyState
          icon={<BarChart3 className="w-6 h-6" />}
          title="Chưa có dữ liệu so sánh năng lực"
          description="Hãy hoàn thành một lần tự đánh giá hoặc đồng bộ kết quả học tập để xem đối chiếu."
          action={
            <button
              type="button"
              onClick={() => navigate("/profile/self-assessment")}
              className="px-4 py-2 bg-red-600 hover:bg-red-700 text-white rounded-lg text-sm font-medium inline-flex items-center gap-1.5 transition-colors shadow-2xs"
            >
              <PenLine className="w-4 h-4" />
              Tự đánh giá ngay
            </button>
          }
        />
      ) : (
        <Card className="shadow-sm border-border">
          <CardContent className="space-y-10 pt-6 pb-8 px-6 md:px-8">
            {items.map((item) => {
              const hasMeasured =
                item.measured !== null && item.measured !== undefined;
              const hasSelf = item.self !== null && item.self !== undefined;
              const flag = normalizeFlag(item.flag, item.measured, item.self);
              const computedGap =
                hasMeasured && hasSelf
                  ? (item.gap ?? (item.self as number) - (item.measured as number))
                  : null;
              const gapText = formatGapText(computedGap);

              return (
                <div
                  key={item.skillId}
                  data-testid={`skill-comparison-item-${item.skillId}`}
                  className="space-y-4"
                >
                  <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2">
                    <div>
                      <span className="font-bold text-lg text-foreground">
                        {item.skillName}
                      </span>
                      {gapText && (
                        <span className="ml-2 text-xs font-medium text-muted">
                          ({gapText})
                        </span>
                      )}
                    </div>
                    <div className="flex items-center gap-2">
                      {flag === "OVER" && (
                        <Badge
                          variant="outline"
                          className="bg-red-50 text-red-700 border-red-200 gap-1 py-1 px-3"
                        >
                          <TrendingUp className="w-3.5 h-3.5" /> Tự đánh giá cao
                          hơn thực tế
                        </Badge>
                      )}
                      {flag === "UNDER" && (
                        <Badge
                          variant="outline"
                          className="bg-yellow-50 text-yellow-700 border-yellow-200 gap-1 py-1 px-3"
                        >
                          <AlertTriangle className="w-3.5 h-3.5" /> Tự đánh giá
                          thấp hơn thực tế
                        </Badge>
                      )}
                      {flag === "MATCH" && (
                        <Badge
                          variant="outline"
                          className="bg-green-50 text-green-700 border-green-200 gap-1 py-1 px-3"
                        >
                          <CheckCircle2 className="w-3.5 h-3.5" /> Đánh giá phù
                          hợp thực tế
                        </Badge>
                      )}
                      {flag === "NO_DATA" && (
                        <Badge
                          variant="outline"
                          className="bg-background/60 text-muted border-border py-1 px-3"
                        >
                          {hasMeasured && !hasSelf
                            ? "Chưa tự đánh giá"
                            : "Chưa có dữ liệu đo"}
                        </Badge>
                      )}
                    </div>
                  </div>

                  {!hasMeasured ? (
                    <div
                      data-testid={`no-measured-note-${item.skillId}`}
                      className="rounded-lg border border-dashed border-border bg-background/60 px-4 py-3 text-sm text-muted flex flex-col sm:flex-row sm:items-center justify-between gap-2"
                    >
                      <span className="flex items-center gap-2">
                        <Info className="w-4 h-4 text-gray-400 shrink-0" />
                        Chưa có dữ liệu đo từ bằng chứng xác thực (LMS, Khảo thí,
                        IOC hoặc Mentor).
                      </span>
                      {hasSelf && (
                        <span className="font-medium text-foreground shrink-0">
                          Tự đánh giá: {item.self}/100
                        </span>
                      )}
                    </div>
                  ) : (
                    <>
                      <div
                        data-testid={`comparison-bar-${item.skillId}`}
                        className="relative pt-7 pb-6"
                      >
                        <div className="flex justify-between text-xs font-medium text-gray-400 mb-2">
                          <span>0</span>
                          <span>25</span>
                          <span>50</span>
                          <span>75</span>
                          <span>100</span>
                        </div>
                        <div className="relative h-4 w-full bg-gray-100 rounded-full">
                          <div
                            data-testid={`measured-bar-${item.skillId}`}
                            className="absolute top-0 left-0 h-full bg-red-500 rounded-full opacity-35"
                            style={{
                              width: `${clampScore(item.measured as number)}%`,
                            }}
                          />
                          {hasSelf && (
                            <div
                              data-testid={`self-marker-${item.skillId}`}
                              className="absolute top-[-6px] bottom-[-6px] w-1.5 -translate-x-1/2 bg-red-600 rounded-full z-10 shadow-sm"
                              style={{
                                left: `${clampScore(item.self as number)}%`,
                              }}
                            >
                              <div className="absolute -top-8 left-1/2 -translate-x-1/2 bg-gray-900 text-white text-xs py-0.5 px-2 rounded whitespace-nowrap">
                                Tự: {item.self}
                              </div>
                            </div>
                          )}
                          <div
                            data-testid={`measured-marker-${item.skillId}`}
                            className="absolute top-[-2px] bottom-[-2px] w-1 -translate-x-1/2 bg-gray-800 rounded-full z-10 shadow-sm"
                            style={{
                              left: `${clampScore(item.measured as number)}%`,
                            }}
                          >
                            <div className="absolute -bottom-7 left-1/2 -translate-x-1/2 bg-surface border text-foreground text-xs py-0.5 px-2 rounded whitespace-nowrap shadow-sm">
                              Đo: {item.measured}
                            </div>
                          </div>
                        </div>
                      </div>

                      <div className="flex flex-wrap justify-between items-center text-xs text-muted gap-4">
                        {!hasSelf ? (
                          <span className="text-amber-700">
                            Chưa có điểm tự đánh giá cho kỹ năng này.
                          </span>
                        ) : (
                          <span />
                        )}
                        <div className="flex items-center gap-4">
                          {hasSelf && (
                            <div className="flex items-center gap-1.5">
                              <div className="w-3 h-3 bg-red-600 rounded-sm"></div>{" "}
                              Tự đánh giá
                            </div>
                          )}
                          <div className="flex items-center gap-1.5">
                            <div className="w-3 h-3 bg-gray-800 rounded-sm"></div>{" "}
                            Kết quả đo
                          </div>
                        </div>
                      </div>
                    </>
                  )}

                  {item.note && (
                    <p className="text-xs text-muted bg-background/60 border border-slate-100 rounded-md px-3 py-2">
                      Ghi chú tự đánh giá: {item.note}
                    </p>
                  )}
                </div>
              );
            })}
          </CardContent>
        </Card>
      )}

      <div className="bg-background/60 p-4 rounded-xl border border-border flex flex-col sm:flex-row gap-4 sm:gap-6 text-sm text-muted">
        <p className="flex items-center gap-2">
          <TrendingUp className="w-4 h-4 text-red-500" /> Lệch &gt; 15 điểm: Tự
          đánh giá cao hơn thực tế
        </p>
        <p className="flex items-center gap-2">
          <AlertTriangle className="w-4 h-4 text-yellow-500" /> Lệch &lt; -15
          điểm: Tự đánh giá thấp hơn thực tế
        </p>
      </div>
    </div>
  );
}
