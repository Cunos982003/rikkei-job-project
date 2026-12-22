import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { StaffJobDetailPage } from "@/pages/staff/StaffJobDetailPage";
import { hrJobsApi, type JobResponse } from "@/api/endpoints/hrJobs.api";
import { staffJobsApi } from "@/api/endpoints/staffJobs.api";
import { internalProposalsApi } from "@/api/endpoints/internalProposals.api";
import { evaluationApi } from "@/api/endpoints/evaluation.api";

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

  it("lets Staff configure IOC batch, mentor, and candidates before approving a PENDING private JD", async () => {
    const pendingPrivateJob: JobResponse = {
      id: "33333333-3333-4333-8333-333333333333",
      companyId: "comp-1",
      companyName: "Rikkei Partner",
      title: "Thực tập React Nội bộ",
      position: "Frontend Intern",
      level: "INTERN",
      type: "INTERNSHIP",
      quantity: 2,
      city: "Hà Nội",
      workMode: "ONSITE",
      deadline: "2026-12-31",
      status: "PENDING",
      visibility: "PRIVATE",
      skills: [],
      createdAt: "2026-10-01T08:00:00Z",
      updatedAt: "2026-10-01T08:00:00Z",
    };

    vi.spyOn(hrJobsApi, "getJob").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: pendingPrivateJob,
      timestamp: new Date().toISOString(),
    });
    vi.spyOn(hrJobsApi, "getEnrolledInterns").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: {
        jobId: pendingPrivateJob.id,
        jobTitle: pendingPrivateJob.title,
        status: "PENDING",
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
    vi.spyOn(internalProposalsApi, "listIocBatches").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: [
        {
          id: "IOC-2026-B1",
          name: "Đợt Mùa Thu 2026",
          status: "OPEN",
          startDate: "2026-09-15",
          endDate: "2026-12-07",
          durationWeeks: 12,
        },
      ],
      timestamp: new Date().toISOString(),
    });
    vi.spyOn(internalProposalsApi, "listMentors").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: [{ id: "mentor-1", email: "mentor@rikkei.test", fullName: "Phạm Minh Đức" }],
      timestamp: new Date().toISOString(),
    });
    vi.spyOn(evaluationApi, "getTemplates").mockResolvedValue([]);
    vi.spyOn(internalProposalsApi, "listCandidateEligibility").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: [
        {
          userId: "cand-1",
          fullName: "Nguyễn Văn A",
          email: "a@rikkei.test",
          classCode: "RA-FE",
          eligible: true,
          alreadyActiveInBatch: false,
          batchSuspended: false,
          globalRevoked: false,
        },
      ],
      timestamp: new Date().toISOString(),
    });
    const approveSpy = vi.spyOn(staffJobsApi, "approveJob").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: { ...pendingPrivateJob, status: "APPROVED" },
      timestamp: new Date().toISOString(),
    });

    renderStaffJobDetail(pendingPrivateJob.id);

    expect(
      await screen.findByText(/Thiết lập Thực tập Nội bộ \(Private JD & IOC\)/i)
    ).toBeInTheDocument();

    const batchSelect = await screen.findByLabelText(/1\. Đợt thực tập IOC/i);
    await waitFor(() => {
      expect(screen.getByRole("option", { name: /IOC-2026-B1/i })).toBeInTheDocument();
    });
    fireEvent.change(batchSelect, { target: { value: "IOC-2026-B1" } });

    const mentorSelect = await screen.findByLabelText(/2\. Giảng viên \/ Mentor phụ trách/i);
    await waitFor(() => {
      expect(screen.getByRole("option", { name: /Phạm Minh Đức/i })).toBeInTheDocument();
    });
    fireEvent.change(mentorSelect, { target: { value: "mentor-1" } });

    const candCheckbox = await screen.findByRole("checkbox");
    fireEvent.click(candCheckbox);

    fireEvent.click(screen.getByRole("button", { name: /Phê duyệt & Kích hoạt JD/i }));

    await waitFor(() => {
      expect(approveSpy).toHaveBeenCalledWith(pendingPrivateJob.id, {
        iocBatchId: "IOC-2026-B1",
        iocBatchName: "Đợt Mùa Thu 2026",
        durationWeeks: 12,
        assignedMentorId: "mentor-1",
        evaluationTemplateId: undefined,
        evaluationTemplateName: undefined,
        enrolledCandidateIds: ["cand-1"],
      });
    });
  });
});
