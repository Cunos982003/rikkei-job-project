import { ArrowDownRight, BriefcaseBusiness, ChartNoAxesColumnIncreasing, Check, ChevronDown, CircleCheck, Search, ShieldCheck, Target, TrendingUp, X } from 'lucide-react'
import { lazy, Suspense, useEffect, useMemo, useRef, useState } from 'react'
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

function normalizeSkillName(name: string): string {
  return name.trim().toLowerCase().replace(/\s*([/+-])\s*/g, '$1').replace(/\s+/g, ' ')
}

export function SkillsPage() {
  const { recommendations, topJobs = [], isSuccess } = useCareerData()
  const userId = useAuthStore((s) => s.user?.id)
  const [requiredOnly, setRequiredOnly] = useState(false)
  const [chartFilter, setChartFilter] = useState<ChartFilter>('ALL')
  const [selectedJobIds, setSelectedJobIds] = useState<string[]>([])
  const [jobSearch, setJobSearch] = useState('')
  const [dropdownOpen, setDropdownOpen] = useState(false)
  const dropdownRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    if (!dropdownOpen) return
    const handlePointerDown = (event: MouseEvent) => {
      if (dropdownRef.current && !dropdownRef.current.contains(event.target as Node)) {
        setDropdownOpen(false)
      }
    }
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') setDropdownOpen(false)
    }
    document.addEventListener('mousedown', handlePointerDown)
    document.addEventListener('keydown', handleKeyDown)
    return () => {
      document.removeEventListener('mousedown', handlePointerDown)
      document.removeEventListener('keydown', handleKeyDown)
    }
  }, [dropdownOpen])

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
    if (selectedJobIds.length === 0) return []
    const selectedSet = new Set(selectedJobIds)
    return availableJobs.filter((job) => selectedSet.has(job.jobId))
  }, [selectedJobIds, availableJobs])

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

  const profileVerifiedByNorm = useMemo(() => {
    const map = new Map<string, number>()
    for (const sk of mySkillsRes?.data ?? []) {
      if (sk.verifiedScore == null) continue
      const displayName = sk.skillName?.trim() || sk.skillCode?.trim()
      if (!displayName) continue
      const norm = normalizeSkillName(displayName)
      const prev = map.get(norm)
      if (prev == null || sk.verifiedScore > prev) {
        map.set(norm, sk.verifiedScore)
      }
    }
    return map
  }, [mySkillsRes?.data])

  const allGaps = getSkillGaps(activeJobs)
  const skillRows = useMemo(() => {
    if (activeJobs.length === 0) return []
    const groups = new Map<string, { skillName: string; verifiedIndex: number | null; requiredIndex: number; gap: number; required: boolean; jobs: Set<string> }>()
    const keyByNormName = new Map<string, string>()

    for (const gap of allGaps) {
      const norm = normalizeSkillName(gap.skillName)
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
        current.required = current.required || gap.required
        current.jobs.add(gap.jobId)
        if (gap.verifiedIndex !== null && (current.verifiedIndex === null || gap.verifiedIndex > current.verifiedIndex)) {
          current.verifiedIndex = gap.verifiedIndex
        }
      }
    }

    for (const [norm, existingKey] of keyByNormName.entries()) {
      const current = groups.get(existingKey)!
      const profileScore = profileVerifiedByNorm.get(norm)
      if (profileScore != null && (current.verifiedIndex === null || profileScore > current.verifiedIndex)) {
        current.verifiedIndex = profileScore
      }
      current.gap = Math.max(0, current.requiredIndex - (current.verifiedIndex ?? 0))
    }

    return Array.from(groups.values()).sort((first, second) => {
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
  }, [activeJobs.length, allGaps, profileVerifiedByNorm])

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
  const matchedVerifiedCount = skillRows.filter((skill) => skill.verifiedIndex !== null).length
  const verifiedCount = activeJobs.length > 0 ? matchedVerifiedCount : profileVerifiedByNorm.size
  const withGaps = skillRows.filter((skill) => skill.gap > 0).length
  const hasContent = availableJobs.length > 0 || profileVerifiedByNorm.size > 0

  return (
    <>
      <PageIntro
        eyebrow="Phát triển năng lực"
        title="Bản đồ kỹ năng của bạn"
        description="Chọn công việc cần đối chiếu để so sánh chỉ số kỹ năng đã xác thực với tiêu chí yêu cầu."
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
            <MetricCard
              label="Kỹ năng đã xác thực"
              value={String(verifiedCount)}
              caption={activeJobs.length > 0 ? `Trên tổng ${skillRows.length} tiêu chí cần đối chiếu` : 'Trong hồ sơ năng lực của bạn'}
              icon={ChartNoAxesColumnIncreasing}
              tone="violet"
            />
            <MetricCard
              label="Khoảng trống kỹ năng"
              value={activeJobs.length > 0 ? String(withGaps) : '—'}
              caption={activeJobs.length > 0 ? 'Tiêu chí thấp hơn mức yêu cầu' : 'Chọn công việc để phân tích khoảng thiếu'}
              icon={ArrowDownRight}
              tone="amber"
            />
            <MetricCard
              label="Vị trí được so sánh"
              value={String(activeJobs.length)}
              caption={activeJobs.length > 0 ? `Đã chọn ${activeJobs.length} công việc` : 'Chưa chọn công việc nào'}
              icon={BriefcaseBusiness}
              tone="blue"
            />
          </div>
          {availableJobs.length > 0 && (
            <Card className="mb-5 overflow-visible relative z-20">
              <CardHeader className="pb-3 flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
                <div>
                  <CardTitle className="text-base">Chọn công việc để so sánh</CardTitle>
                  <CardDescription className="mt-0.5">
                    Tìm kiếm và chọn một hoặc nhiều công việc để lấy tiêu chí yêu cầu đối chiếu với kỹ năng của bạn
                  </CardDescription>
                </div>
                <div className="flex flex-wrap items-center gap-2 shrink-0">
                  <button
                    type="button"
                    onClick={() => setSelectedJobIds(availableJobs.map((j) => j.jobId))}
                    className={`px-3 py-1 rounded-full text-xs font-medium border transition-colors cursor-pointer ${
                      availableJobs.length > 0 && selectedJobIds.length === availableJobs.length
                        ? 'bg-primary text-white border-primary'
                        : 'bg-surface text-muted border-border hover:text-foreground'
                    }`}
                  >
                    Chọn tất cả ({availableJobs.length})
                  </button>
                  {selectedJobIds.length > 0 && (
                    <button
                      type="button"
                      onClick={() => setSelectedJobIds([])}
                      className="px-3 py-1 rounded-full text-xs font-medium border border-border bg-surface text-muted hover:text-foreground transition-colors cursor-pointer"
                    >
                      Bỏ chọn
                    </button>
                  )}
                </div>
              </CardHeader>
              <CardContent>
                <div ref={dropdownRef} className="relative">
                  <button
                    type="button"
                    aria-haspopup="listbox"
                    aria-expanded={dropdownOpen}
                    onClick={() => setDropdownOpen((open) => !open)}
                    className="w-full flex items-center justify-between gap-3 px-3.5 py-2.5 rounded-xl border border-border bg-surface text-xs transition-colors hover:border-primary/60 focus:outline-none focus:ring-2 focus:ring-primary/20 focus:border-primary cursor-pointer"
                  >
                    <span className="flex items-center gap-2 min-w-0">
                      <Search className="w-4 h-4 text-muted shrink-0" />
                      <span className={`truncate ${selectedJobIds.length === 0 ? 'text-muted' : 'text-foreground font-medium'}`}>
                        {selectedJobIds.length === 0
                          ? 'Tìm và chọn công việc để so sánh...'
                          : `Đã chọn ${selectedJobIds.length} công việc — nhấn để thêm hoặc bỏ chọn`}
                      </span>
                    </span>
                    <ChevronDown className={`w-4 h-4 text-muted shrink-0 transition-transform duration-150 ${dropdownOpen ? 'rotate-180' : ''}`} />
                  </button>

                  {dropdownOpen && (
                    <div className="absolute left-0 right-0 top-full mt-1.5 z-30 rounded-xl border border-border bg-surface shadow-lg">
                      <div className="p-2 border-b border-border flex items-center gap-2">
                        <Search className="w-3.5 h-3.5 text-muted shrink-0 ml-1" />
                        <input
                          type="text"
                          value={jobSearch}
                          onChange={(e) => setJobSearch(e.target.value)}
                          placeholder="Tìm theo tên công việc hoặc công ty..."
                          aria-label="Tìm công việc để so sánh"
                          autoFocus
                          className="w-full bg-transparent text-xs text-foreground placeholder:text-muted focus:outline-none py-1"
                        />
                        {jobSearch && (
                          <button
                            type="button"
                            aria-label="Xóa từ khóa tìm kiếm"
                            onClick={() => setJobSearch('')}
                            className="p-1 text-muted hover:text-foreground cursor-pointer"
                          >
                            <X className="w-3.5 h-3.5" />
                          </button>
                        )}
                      </div>

                      <div role="listbox" aria-multiselectable="true" aria-label="Danh sách công việc để so sánh" className="max-h-60 overflow-y-auto p-1.5 space-y-1">
                        {filteredJobOptions.map((job) => {
                          const isSelected = selectedJobIds.includes(job.jobId)
                          const label = job.jobTitle?.trim() || job.jobId
                          return (
                            <button
                              key={job.jobId}
                              type="button"
                              role="option"
                              aria-selected={isSelected}
                              onClick={() => toggleJobSelection(job.jobId)}
                              className={`w-full flex items-center justify-between gap-3 px-2.5 py-2 rounded-lg text-xs transition-colors cursor-pointer text-left ${
                                isSelected
                                  ? 'bg-primary/12 text-foreground font-medium'
                                  : 'text-foreground hover:bg-primary/5'
                              }`}
                            >
                              <span className="flex items-center gap-2.5 min-w-0">
                                <span
                                  className={`w-4 h-4 rounded border flex items-center justify-center shrink-0 transition-colors ${
                                    isSelected
                                      ? 'bg-primary border-primary text-white'
                                      : 'border-border bg-surface'
                                  }`}
                                >
                                  {isSelected && <Check className="w-3 h-3" />}
                                </span>
                                <span className="truncate" title={job.companyName ? `${label} — ${job.companyName}` : label}>
                                  {label}
                                  {job.companyName && (
                                    <span className="text-muted font-normal"> • {job.companyName}</span>
                                  )}
                                </span>
                              </span>
                              <span className="text-[11px] px-2 py-0.5 rounded-full bg-primary/10 text-primary font-semibold shrink-0">
                                {Math.round(job.score)}%
                              </span>
                            </button>
                          )
                        })}
                        {filteredJobOptions.length === 0 && (
                          <p className="text-xs text-muted text-center py-4">Không tìm thấy công việc phù hợp từ khóa.</p>
                        )}
                      </div>

                      <div className="px-3 py-2 border-t border-border flex items-center justify-between text-[11px] text-muted">
                        <span>{selectedJobIds.length}/{availableJobs.length} công việc đã chọn</span>
                        <button
                          type="button"
                          onClick={() => setDropdownOpen(false)}
                          className="font-semibold text-primary hover:underline cursor-pointer"
                        >
                          Xong
                        </button>
                      </div>
                    </div>
                  )}
                </div>

                {activeJobs.length > 0 && (
                  <div className="flex flex-wrap gap-2 mt-3" aria-label="Công việc đã chọn">
                    {activeJobs.map((job) => {
                      const label = job.jobTitle?.trim() || job.jobId
                      return (
                        <span
                          key={job.jobId}
                          className="inline-flex items-center gap-1.5 rounded-full border border-primary/40 bg-primary/10 pl-3 pr-2 py-1 text-xs font-medium text-primary"
                        >
                          <span className="truncate max-w-[240px]" title={job.companyName ? `${label} — ${job.companyName}` : label}>
                            {label}
                            {job.companyName ? ` • ${job.companyName}` : ''}
                          </span>
                          <span className="text-[11px] opacity-80 shrink-0">{Math.round(job.score)}%</span>
                          <button
                            type="button"
                            aria-label={`Bỏ chọn ${label}`}
                            onClick={() => toggleJobSelection(job.jobId)}
                            className="p-0.5 rounded-full hover:bg-primary/20 transition-colors cursor-pointer"
                          >
                            <X className="w-3.5 h-3.5" />
                          </button>
                        </span>
                      )
                    })}
                  </div>
                )}
              </CardContent>
            </Card>
          )}
          {activeJobs.length === 0 ? (
            <Card>
              <CardContent className="py-12 text-center">
                <div className="mx-auto grid size-12 place-items-center rounded-2xl bg-primary-50 text-primary"><BriefcaseBusiness size={21} /></div>
                <p className="mt-4 text-sm font-semibold text-slate-800">Chưa chọn công việc để so sánh</p>
                <p className="mt-1 text-xs text-slate-500">Chọn một hoặc nhiều công việc ở danh sách phía trên để lấy tiêu chí yêu cầu và đối chiếu với kỹ năng của bạn.</p>
              </CardContent>
            </Card>
          ) : skillRows.length === 0 ? (
            <Card>
              <CardContent className="py-12 text-center">
                <div className="mx-auto grid size-12 place-items-center rounded-2xl bg-primary-50 text-primary"><CircleCheck size={21} /></div>
                <p className="mt-4 text-sm font-semibold text-slate-800">Công việc đã chọn chưa có dữ liệu tiêu chí kỹ năng</p>
                <p className="mt-1 text-xs text-slate-500">Kỹ năng sẽ xuất hiện khi công việc có danh sách yêu cầu năng lực.</p>
              </CardContent>
            </Card>
          ) : (
            <>
              <Card>
                <CardHeader className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
                  <div>
                    <CardTitle>Chỉ số hiện tại và mức yêu cầu</CardTitle>
                    <CardDescription className="mt-1">Đối chiếu các tiêu chí của công việc đã chọn với kỹ năng đã xác thực của bạn</CardDescription>
                  </div>
                  <div className="flex flex-wrap items-center gap-2">
                    {([
                      ['ALL', 'Tất cả'],
                      ['VERIFIED', `Đã xác thực (${matchedVerifiedCount})`],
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
                  <CardDescription>Tiêu chí kỹ năng và mức yêu cầu cao nhất từ các công việc đã chọn.</CardDescription>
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
                      {visibleRows.length === 0 ? (
                        <tr>
                          <td colSpan={5} className="px-6 py-8 text-center text-slate-500">
                            Không có tiêu chí nào phù hợp bộ lọc hiện tại.
                          </td>
                        </tr>
                      ) : (
                        visibleRows.map((skill) => (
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
                        ))
                      )}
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
