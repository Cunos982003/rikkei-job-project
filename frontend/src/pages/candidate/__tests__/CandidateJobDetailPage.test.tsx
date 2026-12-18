import { AxiosError, type AxiosHeaders, type InternalAxiosRequestConfig } from "axios";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { CandidateJobDetailPage } from "@/pages/candidate/CandidateJobDetailPage";
import { jobsApi, type JobPostingItem } from "@/api/endpoints/jobs.api";
import { candidateJobsApi } from "@/api/endpoints/candidateJobs.api";
import { recruitmentApi } from "@/api/endpoints/recruitment.api";
import { internshipsApi } from "@/api/endpoints/internships.api";
import { matchApi } from "@/api/endpoints/match.api";
import { useAuthStore } from "@/store/useAuthStore";

function renderCandidateJobDetail(jobId: string) {
  const queryClient = new QueryClient({
    defaultOptions: {
      queries: {
        retry: false,
      },
    },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[`/candidate/jobs/${jobId}`]}>
        <Routes>
          <Route path="/candidate/jobs/:id" element={<CandidateJobDetailPage />} />
          <Route path="/candidate/jobs" element={<div>Danh sách việc làm</div>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>
  );
}

describe("CandidateJobDetailPage", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    useAuthStore.setState({
      user: {
        id: "cand-1",
        email: "candidate@example.com",
        fullName: "Ứng viên kiểm thử",
        role: "CANDIDATE",
      },
      accessToken: "mock-token",
      isAuthenticated: true,
      isLoading: false,
    });

    vi.spyOn(candidateJobsApi, "getSavedJobs").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: [],
      timestamp: new Date().toISOString(),
    });
    vi.spyOn(recruitmentApi, "getMyRecruitments").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: [],
      timestamp: new Date().toISOString(),
    });
    vi.spyOn(internshipsApi, "getMyActiveInternship").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: { userId: "cand-1", hasActiveInternship: false },
      timestamp: new Date().toISOString(),
    });
    vi.spyOn(matchApi, "getMyMatch").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: {
        jobId: "11111111-1111-4111-8111-111111111111",
        userId: "cand-1",
        score: 80,
        belowMinimum: false,
        met: [],
        missing: [],
        computedAt: new Date().toISOString(),
        stale: false,
      },
      timestamp: new Date().toISOString(),
    });
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it("renders standard not-found screen when API returns 404 (e.g. unauthorized private JD)", async () => {
    const config = { headers: {} as AxiosHeaders } as InternalAxiosRequestConfig;
    const notFoundError = new AxiosError(
      "Request failed with status code 404",
      "ERR_BAD_REQUEST",
      config,
      undefined,
      {
        status: 404,
        statusText: "Not Found",
        headers: {} as AxiosHeaders,
        config,
        data: {
          success: false,
          statusCode: 404,
          message: "Không tìm thấy tin tuyển dụng",
          data: null,
        },
      }
    );

    vi.spyOn(jobsApi, "getJobById").mockRejectedValue(notFoundError);

    renderCandidateJobDetail("11111111-1111-4111-8111-111111111111");

    expect(await screen.findByText("Không tìm thấy tin tuyển dụng")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Quay lại danh sách việc làm" })).toBeInTheDocument();
    expect(screen.queryByText("Không thể tải thông tin tin tuyển dụng")).not.toBeInTheDocument();
  });

  it("renders safely when response omits enrolledCandidates and blocks unsafe companyWebsite links", async () => {
    const jobWithoutEnrolled: JobPostingItem = {
      id: "11111111-1111-4111-8111-111111111111",
      title: "Backend Java Intern (IOC)",
      companyId: "comp-1",
      companyName: "Rikkei Corp",
      companyWebsite: "javascript:alert(1)",
      location: "Hà Nội",
      jobType: "INTERNSHIP",
      requiredSkills: ["Java"],
      description: "Thực tập phát triển hệ thống Spring Boot.",
      status: "PUBLISHED",
      createdAt: "2026-10-15T08:00:00Z",
    };

    vi.spyOn(jobsApi, "getJobById").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: jobWithoutEnrolled,
      timestamp: new Date().toISOString(),
    });

    renderCandidateJobDetail(jobWithoutEnrolled.id);

    expect(await screen.findByRole("heading", { name: "Backend Java Intern (IOC)" })).toBeInTheDocument();
    const unsafeLink = screen.queryByRole("link", { name: "javascript:alert(1)" });
    expect(unsafeLink).not.toBeInTheDocument();
  });
});
