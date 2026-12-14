import { zodResolver } from '@hookform/resolvers/zod'
import { BriefcaseBusiness, ChevronLeft, ChevronRight, RefreshCw, Search } from 'lucide-react'
import { useMemo, useState } from 'react'
import { useForm, useWatch } from 'react-hook-form'
import { z } from 'zod'
import { Badge } from '../../components/common/Badge'
import { Button } from '../../components/common/Button'
import { Card, CardContent } from '../../components/common/Card'
import { Input } from '../../components/common/Input'
import { DataPanel, EmptyRecommendations, PageIntro, RecommendationLimitForm, RecommendationList, RequestState } from '../../features/career/components/CareerShared'
import { useCareerData } from '../../features/career/careerUtils'

const searchSchema = z.object({ search: z.string() })
type SearchForm = z.infer<typeof searchSchema>
const PAGE_SIZE = 10
const AI_EXPLANATION_LIMIT = 5

export function RecommendationsPage() {
  const { recommendations, isLoading, isSuccess, refetch } = useCareerData()
  const { register, control } = useForm<SearchForm>({
    resolver: zodResolver(searchSchema),
    defaultValues: { search: '' },
  })
  const search = useWatch({ control, name: 'search', defaultValue: '' })
  const filterKey = `${search}|${recommendations.length}`
  const [pageState, setPageState] = useState({ key: filterKey, page: 1 })
  const page = pageState.key === filterKey ? pageState.page : 1
  const setPage = (next: number | ((prev: number) => number)) => {
    setPageState((prevState) => {
      const prevPage = prevState.key === filterKey ? prevState.page : 1
      const resolved = typeof next === 'function' ? next(prevPage) : next
      return { key: filterKey, page: resolved }
    })
  }
  const showAiExplanation = recommendations.length <= AI_EXPLANATION_LIMIT

  const filtered = useMemo(() => {
    const needle = search.trim().toLocaleLowerCase('vi')
    if (!needle) return recommendations
    return recommendations.filter((item) =>
      [
        item.jobTitle || '',
        item.companyName || '',
        showAiExplanation ? item.explanation : '',
        ...item.skillGaps.map((skill) => skill.skillName),
      ]
        .join(' ')
        .toLocaleLowerCase('vi')
        .includes(needle),
    )
  }, [recommendations, search, showAiExplanation])

  const showPagination = filtered.length >= PAGE_SIZE
  const totalPages = Math.max(1, Math.ceil(filtered.length / PAGE_SIZE))
  const currentPage = Math.min(page, totalPages)
  const pagedItems = useMemo(() => {
    if (!showPagination) return filtered
    const start = (currentPage - 1) * PAGE_SIZE
    return filtered.slice(start, start + PAGE_SIZE)
  }, [filtered, showPagination, currentPage])

  return (
    <>
      <PageIntro
        eyebrow="Cơ hội dành cho bạn"
        title="Việc làm phù hợp"
        description="Thứ tự đề xuất dựa trên mức độ đáp ứng các kỹ năng yêu cầu của từng vị trí."
        action={
          <div className="flex flex-wrap items-end gap-3">
            <RecommendationLimitForm />
            <div className="flex items-center gap-2">
              <Badge variant="default"><BriefcaseBusiness size={13} /> {recommendations.length} vị trí</Badge>
              <Button
                type="button"
                variant="outline"
                size="sm"
                onClick={refetch}
                disabled={isLoading}
                leftIcon={<RefreshCw size={14} className={isLoading ? 'animate-spin' : ''} />}
              >
                Làm mới
              </Button>
            </div>
          </div>
        }
      />
      <RequestState />
      {recommendations.length === 0 && isSuccess && <EmptyRecommendations />}
      {recommendations.length > 0 && (
        <>
          <Card className="mb-4">
            <CardContent className="flex flex-col gap-3 p-4 sm:flex-row sm:items-center sm:justify-between">
              <label className="relative block w-full sm:max-w-md">
                <Search className="absolute left-3 top-1/2 -translate-y-1/2 text-slate-400" size={16} />
                <Input
                  aria-label="Tìm trong đề xuất"
                  className="pl-9"
                  placeholder="Tìm theo tên vị trí, kỹ năng, công ty..."
                  {...register('search')}
                />
              </label>
            </CardContent>
          </Card>
          <p className="mb-3 text-xs text-slate-500">
            {search.trim() ? `${filtered.length} kết quả phù hợp` : 'Ưu tiên vị trí có mức độ phù hợp cao'}
          </p>
          <DataPanel>
            <RecommendationList items={pagedItems} showAiExplanation={showAiExplanation} />
          </DataPanel>
          {showPagination && (
            <div className="mt-4 flex flex-wrap items-center justify-between gap-3 rounded-xl border border-border bg-surface px-4 py-3 text-xs">
              <span className="text-slate-500">
                Trang <span className="font-semibold text-slate-900">{currentPage}</span> / {totalPages} · {filtered.length} gợi ý
              </span>
              <div className="flex items-center gap-1.5">
                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  onClick={() => setPage((prev) => Math.max(1, prev - 1))}
                  disabled={currentPage <= 1}
                  leftIcon={<ChevronLeft size={14} />}
                >
                  Trước
                </Button>
                {Array.from({ length: totalPages }, (_, index) => index + 1).map((pageNumber) => (
                  <Button
                    key={pageNumber}
                    type="button"
                    variant={pageNumber === currentPage ? 'primary' : 'outline'}
                    size="sm"
                    onClick={() => setPage(pageNumber)}
                  >
                    {pageNumber}
                  </Button>
                ))}
                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  onClick={() => setPage((prev) => Math.min(totalPages, prev + 1))}
                  disabled={currentPage >= totalPages}
                  rightIcon={<ChevronRight size={14} />}
                >
                  Sau
                </Button>
              </div>
            </div>
          )}
        </>
      )}
    </>
  )
}
