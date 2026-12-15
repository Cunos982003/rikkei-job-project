import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Award, CheckCircle2, Lock, ShieldAlert, SlidersHorizontal } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Progress } from "@/components/ui/progress";
import { Skeleton } from "@/components/ui/skeleton";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import {
  profileApi,
  type BadgeSummaryItem,
  type CompetencyProfileData,
} from "@/api/endpoints/profile.api";

const SOURCE_LABELS: Record<string, string> = {
  LMS: "LMS",
  EXAM: "Khảo thí",
  INTERNSHIP: "Thực tập IOC",
  PM: "Thực tập PM",
  MENTOR: "Mentor",
};

function renderBadgeIcon(badge: BadgeSummaryItem): string {
  const icon = badge.icon?.trim();
  if (!icon || icon === "award" || icon === "check-circle") {
    return badge.code?.includes("IOC") ? "🚀" : "☕";
  }
  return icon;
}

export interface OverallCompetencyBlockProps {
  userId?: string;
}

export function OverallCompetencyBlock({ userId }: OverallCompetencyBlockProps) {
  const [selectedBadge, setSelectedBadge] = useState<BadgeSummaryItem | null>(null);

  const { data, isLoading, isError } = useQuery<CompetencyProfileData | null>({
    queryKey: ["competency", userId ?? "me"],
    queryFn: async () => {
      const res = userId
        ? await profileApi.getUserCompetency(userId)
        : await profileApi.getMyCompetency();
      return res.data ?? null;
    },
    staleTime: 30 * 1000,
    retry: false,
  });

  if (isLoading) {
    return (
      <div className="space-y-4">
        <Skeleton className="h-32 w-full rounded-xl" />
        <Skeleton className="h-36 w-full rounded-xl" />
      </div>
    );
  }

  if (isError || !data) {
    return null;
  }

  const verifiedSkills = data.skills.filter((s) => s.verifiedScore !== null);

  return (
    <div className="space-y-6">
      {/* 1. Chỉ số năng lực chung */}
      <Card className="bg-gradient-to-r from-blue-900 to-indigo-900 text-white shadow-lg border-0">
        <CardContent className="p-6 sm:p-8 flex flex-col sm:flex-row sm:items-center justify-between gap-4">
          <div>
            <h2 className="text-blue-200 font-medium mb-1 uppercase tracking-wider text-xs sm:text-sm">
              Chỉ số năng lực tổng hợp
            </h2>
            <div className="flex items-baseline gap-3">
              <span className="text-5xl sm:text-6xl font-bold">{data.overallScore}</span>
              <span className="text-lg sm:text-xl text-blue-200">/ 100</span>
            </div>
            <p className="text-xs text-blue-200/80 mt-2">
              Tính trên {data.verifiedSkillCount} kỹ năng đã xác thực theo trọng số nguồn
            </p>
          </div>
          <div className="sm:text-right space-y-2">
            <span className="inline-block bg-white/20 px-4 py-2 rounded-full text-base sm:text-lg font-semibold backdrop-blur-sm">
              Bậc: {data.level}
            </span>
          </div>
        </CardContent>
      </Card>

      {/* 2. Dải huy hiệu đã xác thực */}
      <Card>
        <CardHeader className="pb-3">
          <CardTitle className="text-lg flex items-center gap-2">
            <Award className="h-5 w-5 text-amber-500" />
            <span>Huy hiệu đã xác thực</span>
          </CardTitle>
        </CardHeader>
        <CardContent>
          {data.badges.length === 0 ? (
            <p className="text-sm text-muted-foreground">Chưa có quy tắc huy hiệu nào được cấu hình.</p>
          ) : (
            <div className="flex flex-wrap gap-3">
              {data.badges.map((badge) => (
                <button
                  key={badge.id}
                  type="button"
                  onClick={() => setSelectedBadge(badge)}
                  className={`relative flex flex-col items-center justify-center p-4 w-32 min-h-[7.5rem] rounded-xl border-2 transition-all hover:scale-[1.03] cursor-pointer ${
                    badge.granted
                      ? "border-amber-400 bg-amber-50/70 shadow-sm text-foreground"
                      : "border-slate-200 bg-slate-50 opacity-65 grayscale text-slate-600"
                  }`}
                >
                  <span className="absolute top-2 right-2">
                    {badge.granted ? (
                      <CheckCircle2 className="h-4 w-4 text-emerald-600" />
                    ) : (
                      <Lock className="h-3.5 w-3.5 text-slate-400" />
                    )}
                  </span>
                  <span className="text-3xl mb-2">{renderBadgeIcon(badge)}</span>
                  <span className="text-xs font-semibold text-center leading-tight line-clamp-2">
                    {badge.name}
                  </span>
                  <span className="mt-1 text-[10px] text-muted-foreground">
                    {badge.granted ? "Bấm xem chi tiết" : "Xem điều kiện"}
                  </span>
                </button>
              ))}
            </div>
          )}
        </CardContent>
      </Card>

      {/* 3. Đóng góp từ các nguồn cho từng kỹ năng */}
      {verifiedSkills.length > 0 && (
        <Card>
          <CardHeader className="pb-3">
            <CardTitle className="text-lg">Đóng góp theo nguồn & Chi tiết năng lực</CardTitle>
          </CardHeader>
          <CardContent className="space-y-5">
            {verifiedSkills.map((skill) => (
              <div key={skill.skillId} className="space-y-2 border-b last:border-b-0 pb-4 last:pb-0">
                <div className="flex flex-wrap justify-between items-center gap-2">
                  <div className="flex items-center gap-2 flex-wrap">
                    <span className="font-semibold text-foreground">{skill.skillName}</span>
                    <span className="text-xs bg-slate-100 text-slate-700 px-2 py-0.5 rounded font-medium">
                      {skill.level}
                    </span>
                    {skill.manuallyAdjusted && (
                      <span
                        className="inline-flex items-center gap-1 text-xs bg-amber-50 text-amber-700 border border-amber-200 px-2 py-0.5 rounded font-medium"
                        title={skill.adjustmentReason || "Điểm được điều chỉnh bởi Quản trị viên"}
                      >
                        <SlidersHorizontal className="h-3 w-3" />
                        Chỉnh tay bởi Admin
                      </span>
                    )}
                  </div>
                  <span className="font-bold text-primary">{skill.verifiedScore}/100</span>
                </div>

                <Progress value={skill.verifiedScore ?? 0} className="h-2" />

                {skill.manuallyAdjusted && skill.adjustmentReason && (
                  <p className="text-xs text-amber-700 bg-amber-50/60 border border-amber-100 rounded px-2.5 py-1.5">
                    Lý do điều chỉnh: {skill.adjustmentReason}
                  </p>
                )}

                {skill.contributions.length > 0 ? (
                  <div className="flex flex-wrap gap-1.5 pt-1">
                    {skill.contributions.map((c) => (
                      <span
                        key={c.source}
                        className="text-xs bg-slate-50 border border-slate-200 px-2.5 py-1 rounded-md text-slate-700"
                      >
                        <span className="font-medium">{SOURCE_LABELS[c.source] ?? c.source}:</span>{" "}
                        <span className="font-semibold text-foreground">{c.score}</span>{" "}
                        <span className="text-muted-foreground">
                          (trọng số {c.sourceWeight}% • đóng góp {c.effectiveSharePercent}%)
                        </span>
                      </span>
                    ))}
                  </div>
                ) : (
                  <p className="text-xs text-muted-foreground">
                    Chưa có đóng góp nguồn bằng chứng xác thực.
                  </p>
                )}
              </div>
            ))}
          </CardContent>
        </Card>
      )}

      {/* Dialog xem điều kiện huy hiệu */}
      <Dialog open={!!selectedBadge} onOpenChange={(open) => !open && setSelectedBadge(null)}>
        <DialogContent>
          <DialogHeader>
            <DialogTitle className="flex items-center gap-2 text-xl">
              <span className="text-3xl">{selectedBadge ? renderBadgeIcon(selectedBadge) : "🏅"}</span>
              <span>{selectedBadge?.name}</span>
            </DialogTitle>
            <DialogDescription className="pt-3 text-sm text-foreground space-y-2">
              <span className="block font-semibold text-foreground">Điều kiện đạt huy hiệu:</span>
              <span className="block">{selectedBadge?.ruleDescription}</span>
            </DialogDescription>
          </DialogHeader>
          <div className="mt-2 p-3 bg-slate-50 rounded-lg text-sm space-y-1.5 border">
            {selectedBadge?.granted ? (
              <>
                <p className="text-emerald-700 font-medium flex items-center gap-1.5">
                  <CheckCircle2 className="h-4 w-4 shrink-0" />
                  <span>
                    Đã đạt được{" "}
                    {selectedBadge.grantedAt
                      ? `vào ${new Date(selectedBadge.grantedAt).toLocaleDateString("vi-VN")}`
                      : ""}
                    {selectedBadge.grantedType === "MANUAL"
                      ? " (Admin cấp thủ công)"
                      : " (Xét tự động)"}
                  </span>
                </p>
                {selectedBadge.grantReason && (
                  <p className="text-xs text-muted-foreground">Ghi chú: {selectedBadge.grantReason}</p>
                )}
              </>
            ) : selectedBadge?.revokedAt ? (
              <>
                <p className="text-rose-600 font-medium flex items-center gap-1.5">
                  <ShieldAlert className="h-4 w-4 shrink-0" />
                  <span>
                    Đã bị thu hồi vào {new Date(selectedBadge.revokedAt).toLocaleDateString("vi-VN")}
                  </span>
                </p>
                {selectedBadge.revokeReason && (
                  <p className="text-xs text-muted-foreground">Lý do: {selectedBadge.revokeReason}</p>
                )}
              </>
            ) : (
              <p className="text-slate-600 font-medium flex items-center gap-1.5">
                <Lock className="h-4 w-4 shrink-0" />
                <span>Chưa đạt điều kiện cấp huy hiệu</span>
              </p>
            )}
          </div>
        </DialogContent>
      </Dialog>
    </div>
  );
}
