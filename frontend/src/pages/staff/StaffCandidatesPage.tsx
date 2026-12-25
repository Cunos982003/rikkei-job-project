import { useState, useEffect, useMemo } from "react";
import { useNavigate, useSearchParams, Link } from "react-router-dom";
import { useQuery, keepPreviousData } from "@tanstack/react-query";
import {
  ChevronLeft,
  ChevronRight,
  RefreshCw,
  AlertCircle,
  Users,
  Home,
} from "lucide-react";
import { Button } from "@/components/common/Button";
import { Card, CardContent } from "@/components/common/Card";
import { Skeleton } from "@/components/feedback/Skeleton";
import { StaffCandidateTable } from "@/components/staff/StaffCandidateTable";
import { StaffCandidateFilters } from "@/components/staff/StaffCandidateFilters";
import { profileApi, type StaffProfileReviewsParams, type StaffPendingReview, type Visibility } from "@/api/endpoints/profile.api";

export function StaffCandidatesPage() {
  const navigate = useNavigate();
  const [searchParams, setSearchParams] = useSearchParams();

  // State from URL params
  const [searchInput, setSearchInput] = useState(() => searchParams.get("q") || "");
  const [debouncedSearch, setDebouncedSearch] = useState(() => searchParams.get("q") || "");
  const [classCode, setClassCode] = useState(() => searchParams.get("classCode") || "");
  const [status, setStatus] = useState(() => searchParams.get("status") || "PENDING");
  const [sortBy, setSortBy] = useState<keyof StaffPendingReview>("submittedAt");
  const [sortOrder, setSortOrder] = useState<"asc" | "desc">("asc");
  const [currentPage, setCurrentPage] = useState(() => {
    const pg = searchParams.get("page");
    return pg ? parseInt(pg, 10) || 0 : 0;
  });
  const pageSize = 10;

  // Debounce search input (350ms) and only reset page when trimmed search actually changes
  useEffect(() => {
    const handler = setTimeout(() => {
      const trimmed = searchInput.trim();
      setDebouncedSearch((prev) => {
        if (prev !== trimmed) {
          setCurrentPage(0);
        }
        return trimmed;
      });
    }, 350);
    return () => clearTimeout(handler);
  }, [searchInput]);

  // Build params for API
  const apiParams: StaffProfileReviewsParams = useMemo(() => ({
    q: debouncedSearch || undefined,
    classCode: classCode || undefined,
    status: (status as Visibility) || undefined,
    page: currentPage,
    size: pageSize,
  }), [debouncedSearch, classCode, status, currentPage]);

  // Fetch staff profile reviews
  const {
    data: response,
    isLoading,
    isError,
    refetch,
  } = useQuery({
    queryKey: ["staff", "profile-reviews", apiParams],
    queryFn: async () => {
      return (await profileApi.getStaffProfileReviews(apiParams)).data;
    },
    staleTime: 30 * 1000,
    placeholderData: keepPreviousData,
  });

  const candidates: StaffPendingReview[] = useMemo(() => {
    const raw: StaffPendingReview[] =
      (response as any)?.items ??
      (response as any)?.content ??
      [];
    const sorted = [...raw];
    sorted.sort((a, b) => {
      let cmp = 0;
      if (sortBy === "fullName") {
        cmp = (a.fullName || "").localeCompare(b.fullName || "", "vi");
      } else if (sortBy === "classCode") {
        cmp = (a.classCode || "").localeCompare(b.classCode || "", "vi");
      } else {
        const ta = new Date(a.submittedAt || 0).getTime();
        const tb = new Date(b.submittedAt || 0).getTime();
        cmp = ta - tb;
      }
      return sortOrder === "asc" ? cmp : -cmp;
    });
    return sorted;
  }, [response, sortBy, sortOrder]);

  const handleSort = (field: keyof StaffPendingReview) => {
    if (sortBy === field) {
      setSortOrder((prev) => (prev === "asc" ? "desc" : "asc"));
    } else {
      setSortBy(field);
      setSortOrder("asc");
    }
  };
  const totalElements =
    response?.pagination?.totalElements ??
    response?.totalElements ??
    0;
  const totalPages =
    response?.pagination?.totalPages ??
    response?.totalPages ??
    0;

  // Extract unique class codes from candidates for filter dropdown
  const classCodes = useMemo(() => {
    const codes = candidates.map((c) => c.classCode).filter(Boolean) as string[];
    return [...new Set(codes)].sort();
  }, [candidates]);

  // Sync state to URL params when filters change
  useEffect(() => {
    const params = new URLSearchParams();
    if (debouncedSearch) params.set("q", debouncedSearch);
    if (classCode) params.set("classCode", classCode);
    if (status && status !== "PENDING") params.set("status", status);
    if (currentPage > 0) params.set("page", currentPage.toString());
    const newStr = params.toString();
    const curStr = searchParams.toString();
    if (newStr !== curStr) {
      setSearchParams(params, { replace: true });
    }
  }, [debouncedSearch, classCode, status, currentPage, searchParams, setSearchParams]);
  const handleClearFilters = () => {
    setSearchInput("");
    setDebouncedSearch("");
    setClassCode("");
    setStatus("PENDING");
    setCurrentPage(0);
  };

  const hasActiveFilters = debouncedSearch || classCode || status !== "PENDING";

  const handleRowClick = (candidate: StaffPendingReview) => {
    navigate(`/staff/candidates/${candidate.userId}`);
  };

  return (
    <div className="mx-auto max-w-7xl space-y-6">
      {/* Breadcrumbs */}
      <nav className="flex items-center gap-2 text-sm text-muted" aria-label="Breadcrumb">
        <Link
          to="/staff/candidates"
          className="flex items-center gap-1.5 hover:text-foreground transition-colors font-medium"
        >
          <Home className="h-3.5 w-3.5" />
          <span>Duyệt hồ sơ ứng viên</span>
        </Link>
      </nav>

      {/* Page Header */}
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between border-b border-border pb-4">
        <div>
          <h1 className="text-2xl font-bold text-foreground">Duyệt hồ sơ ứng viên</h1>
          <p className="mt-1 text-sm text-muted">
            Xem và duyệt các hồ sơ ứng viên đang chờ phê duyệt. Sắp xếp theo thời gian gửi cũ nhất trước.
          </p>
        </div>

        <div className="flex items-center gap-2">
          <Button
            variant="outline"
            size="sm"
            leftIcon={<RefreshCw className="h-4 w-4" />}
            onClick={() => void refetch()}
            disabled={isLoading}
          >
            Làm mới
          </Button>
        </div>
      </div>

      {/* Filters */}
      <StaffCandidateFilters
        q={searchInput}
        onQChange={(q) => {
          setSearchInput(q);
        }}
        classCode={classCode}
        onClassCodeChange={(cc) => {
          setClassCode(cc);
          setCurrentPage(0);
        }}
        classCodes={classCodes}
        status={status}
        onStatusChange={(st) => {
          setStatus(st);
          setCurrentPage(0);
        }}
        isLoading={isLoading}
      />

      {/* Candidate Table */}
      <Card>
        <CardContent className="p-0">
          {isLoading ? (
            <div className="p-6 space-y-4">
              {[...Array(5)].map((_, i) => (
                <Skeleton key={i} className="h-16 border border-border-subtle rounded-lg" />
              ))}
            </div>
          ) : isError ? (
            <div className="flex flex-col items-center justify-center p-12 text-center">
              <div className="rounded-full bg-danger-light p-3 text-danger mb-3">
                <AlertCircle className="h-6 w-6" />
              </div>
              <h3 className="text-base font-semibold text-foreground">Không thể tải danh sách hồ sơ</h3>
              <p className="mt-1 text-sm text-muted max-w-md">
                Đã có sự cố kết nối tới máy chủ. Vui lòng kiểm tra lại đường truyền mạng hoặc thử lại sau.
              </p>
              <Button
                variant="outline"
                size="sm"
                className="mt-4"
                leftIcon={<RefreshCw className="h-4 w-4" />}
                onClick={() => void refetch()}
              >
                Thử lại
              </Button>
            </div>
          ) : candidates.length === 0 ? (
            <div className="flex flex-col items-center justify-center p-12 text-center notranslate" translate="no">
              <div className="rounded-full bg-slate-100 p-3 text-slate-400 mb-3">
                <Users className="h-6 w-6" />
              </div>
              <h3 className="text-base font-semibold text-foreground">Không tìm thấy hồ sơ nào</h3>
              <p className="mt-1 text-sm text-muted max-w-md">
                <span>
                  {hasActiveFilters
                    ? "Không có hồ sơ nào khớp với tiêu chí tìm kiếm hoặc bộ lọc hiện tại."
                    : "Không có hồ sơ nào đang chờ duyệt."}
                </span>
              </p>
              {hasActiveFilters && (
                <Button
                  variant="outline"
                  size="sm"
                  className="mt-4"
                  onClick={handleClearFilters}
                >
                  Xóa bộ lọc
                </Button>
              )}
            </div>
          ) : (
            <>
              <StaffCandidateTable
                candidates={candidates}
                sortBy={sortBy}
                sortOrder={sortOrder}
                onSort={handleSort}
                onRowClick={handleRowClick}
                isLoading={false}
                emptyMessage="Không có hồ sơ nào trong hàng chờ duyệt"
              />

              {/* Pagination */}
              {totalElements > 0 && (
                <div className="flex flex-col sm:flex-row items-center justify-between gap-3 px-6 py-4 border-t border-border text-xs text-muted">
                  <div>
                    Hiển thị{" "}
                    <span className="font-semibold text-foreground">
                      {currentPage * pageSize + 1}
                    </span>{" "}
                    -{" "}
                    <span className="font-semibold text-foreground">
                      {Math.min((currentPage + 1) * pageSize, totalElements)}
                    </span>{" "}
                    trong tổng số{" "}
                    <span className="font-semibold text-foreground">{totalElements}</span> hồ sơ
                  </div>

                  <div className="flex items-center gap-2">
                    <Button
                      variant="outline"
                      size="sm"
                      disabled={currentPage === 0 || isLoading}
                      onClick={() => setCurrentPage((p) => Math.max(0, p - 1))}
                      leftIcon={<ChevronLeft className="h-4 w-4" />}
                    >
                      Trang trước
                    </Button>
                    <span className="px-2 text-foreground font-medium">
                      Trang {currentPage + 1} / {Math.max(1, totalPages)}
                    </span>
                    <Button
                      variant="outline"
                      size="sm"
                      disabled={currentPage >= totalPages - 1 || isLoading}
                      onClick={() => setCurrentPage((p) => p + 1)}
                      rightIcon={<ChevronRight className="h-4 w-4" />}
                    >
                      Trang sau
                    </Button>
                  </div>
                </div>
              )}
            </>
          )}
        </CardContent>
      </Card>
    </div>
  );
}