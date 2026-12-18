import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { StaffJobDetailPage } from "@/pages/staff/StaffJobDetailPage";
import { hrJobsApi, type JobResponse } from "@/api/endpoints/hrJobs.api";
import { internalProposalsApi } from "@/api/endpoints/internalProposals.api";

function renderStaffJobDetail(jobId: string) {
  const queryClient = new QueryClient({
    defaultOptions: {
      queries: {
        retry: false,
      },
    },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[`/staff/jobs/${jobId}`]}>
        <Routes>
          <Route path="/staff/jobs/:id" element={<StaffJobDetailPage />} />
          <Route path="/staff/jobs" element={<div>Danh sách JD Staff</div>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>
  );
}

describe("StaffJobDetailPage", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it("handles a private JD response missing enrolledCandidates without crashing", async () => {
    const jobMissingEnrolled: JobResponse = {
      id: "22222222-2222-4222-8222-222222222222",
      companyId: "comp-1",
      companyName: "Rikkei Partner",
      title: "Thực tập sinh Backend Nội bộ",
      position: "Java Backend Intern",
      level: "INTERN",
      type: "INTERNSHIP",
      quantity: 3,
      city: "Hà Nội",
      workMode: "ONSITE",
      deadline: "2026-12-31",
      status: "APPROVED",
      visibility: "PRIVATE",
      iocBatchId: "IOC-2026-B1",
      skills: [],
      createdAt: "2026-10-01T08:00:00Z",
      updatedAt: "2026-10-01T08:00:00Z",
    };

    vi.spyOn(hrJobsApi, "getJob").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: jobMissingEnrolled,
      timestamp: new Date().toISOString(),
    });
    vi.spyOn(hrJobsApi, "getEnrolledInterns").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: {
        jobId: jobMissingEnrolled.id,
        jobTitle: jobMissingEnrolled.title,
        status: "APPROVED",
        visibility: "PRIVATE",
        interns: [],
      },
      timestamp: new Date().toISOString(),
    });
    vi.spyOn(internalProposalsApi, "getProposalByJob").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: null as unknown as Awaited<ReturnType<typeof internalProposalsApi.getProposalByJob>>["data"],
      timestamp: new Date().toISOString(),
    });

    renderStaffJobDetail(jobMissingEnrolled.id);

    expect(
      await screen.findByRole("heading", { name: "Thực tập sinh Backend Nội bộ" })
    ).toBeInTheDocument();
    expect(
      await screen.findByText("Chưa có học viên nào được ghi danh vào JD này.")
    ).toBeInTheDocument();
  });
});
