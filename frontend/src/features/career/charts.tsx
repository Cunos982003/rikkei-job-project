import type { JobRecommendation } from "../../api/endpoints/career.api";

function formatRoleTitle(title?: string): string | null {
  if (!title || !title.trim()) return null;
  let cleaned = title.trim();
  let prev = "";
  while (cleaned !== prev) {
    prev = cleaned;
    cleaned = cleaned
      .replace(/\s*#\d+\s*$/, "")
      .replace(/\s*\(Đợt\s*\d+\)\s*$/i, "")
      .replace(/\s*\((INTERN|FRESHER|JUNIOR|MID|MIDDLE|SENIOR|LEAD)\)\s*$/i, "")
      .replace(/\s+[-–]?\s*\d{4,}\s*$/, "")
      .trim();
  }
  return cleaned || null;
}

function normalizeRoleKey(title?: string): string | null {
  const formatted = formatRoleTitle(title);
  return formatted ? formatted.toLowerCase() : null;
}

export function ScoreChart({ recommendations }: { recommendations: JobRecommendation[] }) {
  const sorted = [...recommendations].sort((a, b) => b.score - a.score);
  const roleCount = new Map<string, number>();
  const diverse: JobRecommendation[] = [];

  for (const item of sorted) {
    const key = normalizeRoleKey(item.jobTitle);
    if (key) {
      roleCount.set(key, (roleCount.get(key) ?? 0) + 1);
      if (roleCount.get(key) === 1 && diverse.length < 7) {
        diverse.push(item);
      }
    } else if (diverse.length < 7) {
      diverse.push(item);
    }
  }

  return (
    <div className="space-y-3" aria-label="Điểm phù hợp theo vị trí">
      {diverse.map((item) => {
        const displayName = formatRoleTitle(item.jobTitle) || item.jobId;
        const key = normalizeRoleKey(item.jobTitle);
        const sameRoleCount = key ? roleCount.get(key) ?? 1 : 1;
        const baseTooltip = item.companyName ? `${displayName} — ${item.companyName}` : displayName;
        const tooltipLabel = sameRoleCount > 1 ? `${baseTooltip} (${sameRoleCount} vị trí cùng nhóm)` : baseTooltip;
        return (
          <div key={item.jobId} className="flex items-center gap-3 text-xs">
            <span
              className="w-36 sm:w-48 truncate text-slate-400 font-medium hover:text-slate-200 transition-colors"
              title={tooltipLabel}
            >
              {displayName}
            </span>
            <div className="h-3 flex-1 overflow-hidden rounded-full bg-slate-100">
              <div
                className="h-full rounded-full bg-primary"
                style={{ width: `${Math.min(100, Math.max(0, item.score))}%` }}
              />
            </div>
            <span className="w-10 text-right font-semibold">{Math.round(item.score)}%</span>
          </div>
        );
      })}
    </div>
  );
}

export function SkillComparisonChart({ data }: {
  data: { skillName: string; chartLabel: string; verified: number; hasVerified?: boolean; requiredIndex: number }[];
}) {
  return (
    <div className="space-y-4" aria-label="So sánh kỹ năng đã xác thực và mức yêu cầu">
      <p className="text-xs text-muted"><span className="text-primary">■</span> Đã xác thực &nbsp; <span className="text-slate-400">■</span> Mức yêu cầu</p>
      {data.map((skill) => (
        <div key={skill.skillName} className="text-xs">
          <p className="mb-1 font-medium" title={skill.skillName}>{skill.chartLabel}</p>
          <div className="mt-1 flex items-center gap-2">
            <span className="sr-only">Đã xác thực</span>
            <div className="h-2 flex-1 overflow-hidden rounded-full bg-slate-100">
              <div className="h-full rounded-full bg-primary" style={{ width: `${Math.min(100, Math.max(0, skill.verified))}%` }} />
            </div>
            <span className="w-8 text-right text-muted">{skill.verified}</span>
          </div>
          {skill.requiredIndex > 0 && (
            <div className="mt-1 flex items-center gap-2">
              <span className="sr-only">Mức yêu cầu</span>
              <div className="h-2 flex-1 overflow-hidden rounded-full bg-slate-100">
                <div className="h-full rounded-full bg-slate-400" style={{ width: `${Math.min(100, Math.max(0, skill.requiredIndex))}%` }} />
              </div>
              <span className="w-8 text-right text-muted">{skill.requiredIndex}</span>
            </div>
          )}
        </div>
      ))}
    </div>
  );
}
