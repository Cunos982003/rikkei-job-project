import { ArrowDownRight, BriefcaseBusiness, ChartNoAxesColumnIncreasing, Check, CircleCheck, Search, ShieldCheck, Target, TrendingUp } from 'lucide-react'
import { lazy, Suspense, useMemo, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { profileApi } from '../../api/endpoints/profile.api'
import { candidateKeys } from '../../api/queryKeys'
import { useAuthStore } from '../../store/useAuthStore'
import { Badge } from '../../components/common/Badge'
import { Button } from '../../components/common/Button'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '../../components/common/Card'
import { ChartLoading, EmptyRecommendations, MetricCard, PageIntro, RequestState } from '../../features/career/components/CareerShared'
import { getSkillGaps, useCareerData } from '../../features/career/careerUtils'

const SkillComparisonChart = lazy(() => import('../../features/career/charts').then((module) => ({ default: module.SkillComparisonChart })))

type ChartFilter = 'ALL' | 'VERIFIED' | 'GAP'

export function SkillsPage() {
  const { recommendations, topJobs = [], isSuccess } = useCareerData()
  const userId = useAuthStore((s) => s.user?.id)
  const [requiredOnly, setRequiredOnly] = useState(false)
  const [chartFilter, setChartFilter] = useState<ChartFilter>('ALL')
  const [selectedJobIds, setSelectedJobIds] = useState<string[]>([])
  const [jobSearch, setJobSearch] = useState('')

  const availableJobs = useMemo(() => {
    const byId = new Map<string, (typeof recommendations)[number]>()
    for (const job of [...topJobs, ...recommendations]) {
      if (!job?.jobId || byId.has(job.jobId)) continue
      byId.set(job.jobId, job)
    }
    return Array.from(byId.values()).sort((a, b) => b.score - a.score)
  }, [topJobs, recommendations])

  const filteredJobOptions = useMemo(() => {
    const kw = jobSearch.trim().toLowerCase()
    if (!kw) return availableJobs
    return availableJobs.filter((job) =>
      `${job.jobTitle || ''} ${job.companyName || ''}`.toLowerCase().includes(kw)
    )
  }, [availableJobs, jobSearch])

  const activeJobs = useMemo(() => {
    if (selectedJobIds.length === 0) return recommendations
    const selectedSet = new Set(selectedJobIds)
    const matched = availableJobs.filter((job) => selectedSet.has(job.jobId))
    return matched.length > 0 ? matched : recommendations
  }, [selectedJobIds, availableJobs, recommendations])

  const toggleJobSelection = (jobId: string) => {
    setSelectedJobIds((prev) =>
      prev.includes(jobId) ? prev.filter((id) => id !== jobId) : [...prev, jobId]
    )
  }

  const { data: mySkillsRes } = useQuery({
    queryKey: candidateKeys.skills.byUser(userId),
    queryFn: async () => {
      try {
        return await profileApi.getMySkills()
      } catch {
        return { success: true, statusCode: 200, message: '', data: [], timestamp: '' }
      }
    },
    enabled: Boolean(userId),
    staleTime: 60 * 1000,
    retry: false,
  })

  const allGaps = getSkillGaps(activeJobs)
  const skillRows = useMemo(() => {
    const groups = new Map<string, { skillName: string; verifiedIndex: number | null; requiredIndex: number; gap: number; required: boolean; jobs: Set<string> }>()
    const keyByNormName = new Map<string, string>()

    for (const gap of allGaps) {
      const norm = gap.skillName.trim().toLowerCase()
      const existingKey = keyByNormName.get(norm) ?? gap.skillName
      const current = groups.get(existingKey)
      if (!current) {
        keyByNormName.set(norm, gap.skillName)
        groups.set(gap.skillName, {
          skillName: gap.skillName,
          verifiedIndex: gap.verifiedIndex,
          requiredIndex: gap.requiredIndex,
          gap: gap.gap,
          required: gap.required,
          jobs: new Set([gap.jobId]),
        })
      } else {
        current.requiredIndex = Math.max(current.requiredIndex, gap.requiredIndex)
        current.gap = Math.max(current.gap, gap.gap)
        current.required = current.required || gap.required
        current.jobs.add(gap.jobId)
        if (gap.verifiedIndex !== null && (current.verifiedIndex === null || gap.verifiedIndex > current.verifiedIndex)) {
          current.verifiedIndex = gap.verifiedIndex
        }
      }
    }

    for (const sk of mySkillsRes?.data ?? []) {
      if (sk.verifiedScore == null) continue
      const displayName = sk.skillName?.trim() || sk.skillCode?.trim()
      if (!displayName) continue
      const norm = displayName.toLowerCase()
      const existingKey = keyByNormName.get(norm)
      if (existingKey) {
        const current = groups.get(existingKey)!
        if (current.verifiedIndex === null || sk.verifiedScore > current.verifiedIndex) {
          current.verifiedIndex = sk.verifiedScore
        }
        current.gap = Math.max(0, current.requiredIndex - current.verifiedIndex)
      } else {
        keyByNormName.set(norm, displayName)
        groups.set(displayName, {
          skillName: displayName,
          verifiedIndex: sk.verifiedScore,
          requiredIndex: 0,
          gap: 0,
          required: false,
          jobs: new Set<string>(),
        })
      }
    }

    return Array.from(groups.values()).sort((first, second) => {
      if (selectedJobIds.length > 0) {
        const firstInSelectedJob = first.requiredIndex > 0 ? 1 : 0
        const secondInSelectedJob = second.requiredIndex > 0 ? 1 : 0
        if (firstInSelectedJob !== secondInSelectedJob) {
          return secondInSelectedJob - firstInSelectedJob
        }
      }
      const firstVerified = first.verifiedIndex !== null ? 1 : 0
      const secondVerified = second.verifiedIndex !== null ? 1 : 0
      if (firstVerified !== secondVerified) {
        return secondVerified - firstVerified
      }
      if (firstVerified === 1 && secondVerified === 1 && first.verifiedIndex !== second.verifiedIndex) {
        return (second.verifiedIndex ?? 0) - (first.verifiedIndex ?? 0)
      }
      return second.gap - first.gap
    })
  }, [allGaps, mySkillsRes?.data, selectedJobIds.length])

  const visibleRows = requiredOnly ? skillRows.filter((skill) => skill.required) : skillRows
  const chartRows = useMemo(() => {
    const filtered =
      chartFilter === 'VERIFIED'
        ? visibleRows.filter((s) => s.verifiedIndex !== null)
        : chartFilter === 'GAP'
          ? [...visibleRows].filter((s) => s.gap > 0).sort((a, b) => b.gap - a.gap)
          : visibleRows
    return filtered.slice(0, 12)
  }, [visibleRows, chartFilter])

  const chartData = chartRows.map((skill) => ({
    ...skill,
    verified: skill.verifiedIndex ?? 0,
    hasVerified: skill.verifiedIndex !== null,
    chartLabel: skill.skillName.length > 18 ? `${skill.skillName.slice(0, 16)}…` : skill.skillName,
  }))
  const verifiedCount = skillRows.filter((skill) => skill.verifiedIndex !== null).length
  const withGaps = skillRows.filter((skill) => skill.gap > 0).length
  const hasContent = recommendations.length > 0 || verifiedCount > 0

  return (
    <>
      <PageIntro
        eyebrow="Phát triển năng lực"
        title="Bản đồ kỹ năng của bạn"
        description="So sánh chỉ số kỹ năng đã xác thực với yêu cầu từ những công việc được đề xuất."
        action={
          <Button
            onClick={() => setRequiredOnly((only) => !only)}
            variant={requiredOnly ? 'secondary' : 'outline'}
          >
            <Target size={15} />
            {requiredOnly ? 'Đang xem kỹ năng bắt buộc' : 'Lọc kỹ năng bắt buộc'}
          </Button>
        }
      />
      <RequestState />
      {!hasContent && isSuccess && <EmptyRecommendations />}
      {hasContent && (
        <>
          <div className="mb-5 grid gap-4 sm:grid-cols-3">
            <MetricCard label="Kỹ năng đã xác thực" value={String(verifiedCount)} caption={`Trên tổng ${skillRows.length} kỹ năng được phân tích`} icon={ChartNoAxesColumnIncreasing} tone="violet" />
            <MetricCard label="Khoảng trống kỹ năng" value={String(withGaps)} caption="Chỉ số hiện tại thấp hơn yêu cầu" icon={ArrowDownRight} tone="amber" />
            <MetricCard
              label="Vị trí được so sánh"
              value={String(activeJobs.length)}
              caption={selectedJobIds.length > 0 ? `Đã chọn ${selectedJobIds.length} công việc` : 'Dựa trên đề xuất hiện tại'}
              icon={BriefcaseBusiness}
              tone="blue"
            />
          </div>
          {availableJobs.length > 0 && (
            <Card className="mb-5">
              <CardHeader className="pb-3 flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
                <div>
                  <CardTitle className="text-base">Chọn công việc để so sánh</CardTitle>
                  <CardDescription className="mt-0.5">
                    Chọn một hoặc nhiều công việc bên dưới để đối chiếu yêu cầu kỹ năng với hồ sơ của bạn
                  </CardDescription>
                </div>
                <div className="flex items-center gap-2 shrink-0">
                  {availableJobs.length > 5 && (
                    <div className="relative">
                      <Search className="w-3.5 h-3.5 text-muted absolute left-2.5 top-1/2 -translate-y-1/2 pointer-events-none" />
                      <input
                        type="text"
                        value={jobSearch}
                        onChange={(e) => setJobSearch(e.target.value)}
                        placeholder="Tìm công việc..."
                        aria-label="Tìm công việc để so sánh"
                        className="pl-8 pr-3 py-1 text-xs rounded-lg border border-border bg-surface text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20 focus:border-primary"
                      />
                    </div>
                  )}
                  <button
                    type="button"
                    onClick={() => setSelectedJobIds([])}
                    className={`px-3 py-1 rounded-full text-xs font-medium border transition-colors cursor-pointer ${
                      selectedJobIds.length === 0
                        ? 'bg-primary text-white border-primary'
                        : 'bg-surface text-muted border-border hover:text-foreground'
                    }`}
                  >
                    Tất cả ({recommendations.length})
                  </button>
                </div>
              </CardHeader>
              <CardContent>
                <div className="flex flex-wrap gap-2 max-h-40 overflow-y-auto pr-1">
                  {filteredJobOptions.map((job) => {
                    const isSelected = selectedJobIds.includes(job.jobId)
                    const label = job.jobTitle?.trim() || job.jobId
                    return (
                      <button
                        key={job.jobId}
                        type="button"
                        aria-pressed={isSelected}
                        onClick={() => toggleJobSelection(job.jobId)}
                        className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-medium border transition-all cursor-pointer text-left ${
                          isSelected
                            ? 'bg-primary/15 text-primary border-primary font-semibold'
                            : 'bg-surface text-foreground border-border hover:border-primary/50'
                        }`}
                      >
                        {isSelected && <Check className="w-3.5 h-3.5 shrink-0" />}
                        <span className="truncate max-w-[220px]" title={job.companyName ? `${label} — ${job.companyName}` : label}>
                          {label}
                        </span>
                        {job.companyName && (
                          <span className="text-[11px] text-muted truncate max-w-[130px]">
                            • {job.companyName}
                          </span>
                        )}
                        <span className="text-[11px] px-1.5 py-0.5 rounded bg-slate-100 text-slate-700 font-semibold shrink-0">
                          {Math.round(job.score)}%
                        </span>
                      </button>
                    )
                  })}
                  {filteredJobOptions.length === 0 && (
                    <p className="text-xs text-muted py-2">Không tìm thấy công việc phù hợp từ khóa.</p>
                  )}
                </div>
              </CardContent>
            </Card>
          )}
          {skillRows.length === 0 ? (
            <Card>
              <CardContent className="py-12 text-center">
                <div className="mx-auto grid size-12 place-items-center rounded-2xl bg-primary-50 text-primary"><CircleCheck size={21} /></div>
                <p className="mt-4 text-sm font-semibold text-slate-800">Chưa có dữ liệu kỹ năng để so sánh</p>
                <p className="mt-1 text-xs text-slate-500">Kỹ năng sẽ xuất hiện khi API trả về thông tin yêu cầu của vị trí.</p>
              </CardContent>
            </Card>
          ) : (
            <>
              <Card>
                <CardHeader className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
                  <div>
                    <CardTitle>Chỉ số hiện tại và mức yêu cầu</CardTitle>
                    <CardDescription className="mt-1">Ưu tiên hiển thị các kỹ năng đã xác thực của bạn cùng các kỹ năng cần bổ sung</CardDescription>
                  </div>
                  <div className="flex flex-wrap items-center gap-2">
                    {([
                      ['ALL', 'Tất cả'],
                      ['VERIFIED', `Đã xác thực (${verifiedCount})`],
                      ['GAP', `Cần bổ sung (${withGaps})`],
                    ] as const).map(([key, label]) => (
                      <button
                        key={key}
                        type="button"
                        onClick={() => setChartFilter(key)}
                        className={`px-2.5 py-1 rounded-full text-xs font-medium border transition-colors cursor-pointer ${
                          chartFilter === key
                            ? 'bg-primary text-white border-primary'
                            : 'bg-surface text-muted border-border hover:text-foreground'
                        }`}
                      >
                        {label}
                      </button>
                    ))}
                    <Badge variant="default"><TrendingUp size={13} /> Thang điểm 0–100</Badge>
                  </div>
                </CardHeader>
                <CardContent>
                  {chartData.length === 0 ? (
                    <p className="py-6 text-center text-xs text-muted">Không có kỹ năng nào phù hợp bộ lọc hiện tại.</p>
                  ) : (
                    <Suspense fallback={<ChartLoading />}>
                      <SkillComparisonChart data={chartData} />
                    </Suspense>
                  )}
                </CardContent>
              </Card>
              <Card className="mt-5 overflow-hidden">
                <CardHeader className="border-b border-slate-100">
                  <CardTitle>Chi tiết khoảng trống</CardTitle>
                  <CardDescription>Kỹ năng đã xác thực và mức yêu cầu cao nhất từ các vị trí đề xuất.</CardDescription>
                </CardHeader>
                <div className="overflow-x-auto">
                  <table className="w-full min-w-[620px] text-left text-xs">
                    <thead className="bg-slate-50/80 text-[10px] uppercase tracking-wider text-slate-400">
                      <tr>
                        <th className="px-6 py-3 font-semibold">Kỹ năng</th>
                        <th className="px-4 py-3 font-semibold">Chỉ số xác thực</th>
                        <th className="px-4 py-3 font-semibold">Mức yêu cầu</th>
                        <th className="px-4 py-3 font-semibold">Khoảng thiếu</th>
                        <th className="px-6 py-3 font-semibold">Loại</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100">
                      {visibleRows.map((skill) => (
                        <tr key={skill.skillName} className="hover:bg-slate-50/70">
                          <td className="px-6 py-4 font-medium text-slate-800">{skill.skillName}</td>
                          <td className="px-4 py-4 text-slate-600">{skill.verifiedIndex === null ? <span className="text-slate-400">Chưa có dữ liệu</span> : <span className="font-semibold text-emerald-600">{skill.verifiedIndex}/100</span>}</td>
                          <td className="px-4 py-4 text-slate-600">{skill.requiredIndex > 0 ? `${skill.requiredIndex}/100` : <span className="text-slate-400">—</span>}</td>
                          <td className="px-4 py-4">
                            {skill.requiredIndex === 0 ? (
                              <span className="font-semibold text-emerald-600">Đã xác thực</span>
                            ) : (
                              <span className={`font-semibold ${skill.gap > 0 ? 'text-amber-600' : 'text-emerald-600'}`}>
                                {skill.gap > 0 ? `-${skill.gap}` : 'Đạt'}
                              </span>
                            )}
                          </td>
                          <td className="px-6 py-4">
                            {skill.requiredIndex === 0 ? (
                              <Badge variant="verified">Hồ sơ năng lực</Badge>
                            ) : (
                              <Badge variant={skill.required ? 'warning' : 'default'}>{skill.required ? 'Bắt buộc' : 'Ưu tiên'}</Badge>
                            )}
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
                <CardContent className="flex items-start gap-2 border-t border-slate-100 py-4 text-[11px] leading-5 text-slate-400">
                  <ShieldCheck className="mt-0.5 shrink-0" size={14} />
                  Chỉ số tự khai không được cộng vào năng lực chính thức. Một kỹ năng có thể xuất hiện ở nhiều vị trí; bảng tổng hợp mức yêu cầu cao nhất.
                </CardContent>
              </Card>
            </>
          )}
        </>
      )}
    </>
  )
}
