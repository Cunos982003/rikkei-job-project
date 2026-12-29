import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { HrJobFormPage } from "@/pages/hr/HrJobFormPage";
import { hrJobsApi } from "@/api/endpoints/hrJobs.api";
import { internalProposalsApi } from "@/api/endpoints/internalProposals.api";
import { skillsApi } from "@/api/endpoints/skills.api";

function renderHrJobForm(initialPath = "/hr/jobs/new") {
  const queryClient = new QueryClient({
    defaultOptions: {
      queries: {
        retry: false,
      },
    },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[initialPath]}>
        <Routes>
          <Route path="/hr/jobs/new" element={<HrJobFormPage />} />
          <Route path="/hr/jobs/:id/edit" element={<HrJobFormPage />} />
          <Route path="/hr/jobs" element={<div>Danh sách JD HR</div>} />
          <Route path="/hr/internal-proposals" element={<div>Đề xuất Thực tập Nội bộ HR</div>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>
  );
}

describe("HrJobFormPage", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    vi.spyOn(skillsApi, "getSkills").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: [{ id: "JAVA", code: "JAVA", name: "Java", group: "BACKEND" }],
      timestamp: new Date().toISOString(),
    });
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it("removes preferred batch field on public internship JDs and removes internal internship setup on HR private JDs", async () => {
    renderHrJobForm("/hr/jobs/new?type=INTERNSHIP");

    // Public INTERNSHIP JD should not show preferredBatch field, only durationWeeks
    expect(screen.queryByLabelText(/Đợt thực tập/i)).not.toBeInTheDocument();
    expect(screen.getByLabelText(/Thời lượng thực tập \(tuần\)/i)).toBeInTheDocument();

    // Switch to Private JD
    fireEvent.click(screen.getByRole("button", { name: /Nội bộ \(Private/i }));

    expect(
      screen.queryByText(/Thiết lập Thực tập Nội bộ \(Private JD & IOC\)/i)
    ).not.toBeInTheDocument();
    expect(screen.queryByLabelText(/Đợt thực tập IOC/i)).not.toBeInTheDocument();
    expect(screen.queryByLabelText(/Assign Mentor/i)).not.toBeInTheDocument();
    expect(screen.queryByLabelText(/Ứng viên tham gia/i)).not.toBeInTheDocument();

    const quantityInput = screen.getByLabelText(/Số lượng tuyển/i);
    expect(quantityInput).not.toHaveAttribute("readonly");
    fireEvent.change(quantityInput, { target: { value: "5" } });
    expect(quantityInput).toHaveValue(5);
  });

  it("submits a new HR private JD without batch, mentor, or candidate setup", async () => {
    const createSpy = vi.spyOn(hrJobsApi, "createJob").mockResolvedValue({
      success: true,
      statusCode: 201,
      message: "Created",
      data: {
        id: "job-priv-1",
        title: "Thực tập Backend Nội bộ",
        position: "Backend Intern",
        level: "INTERN",
        type: "INTERNSHIP",
        quantity: 4,
        workMode: "ONSITE",
        deadline: "2026-12-31",
        status: "DRAFT",
        visibility: "PRIVATE",
        skills: [],
        updatedAt: "2026-12-22T00:00:00Z",
      },
      timestamp: new Date().toISOString(),
    });

    renderHrJobForm("/hr/jobs/new?visibility=PRIVATE&type=INTERNSHIP");

    fireEvent.change(screen.getByLabelText(/Tiêu đề tin tuyển dụng/i), {
      target: { value: "Thực tập Backend Nội bộ" },
    });
    fireEvent.change(screen.getByLabelText(/Vị trí tuyển dụng/i), {
      target: { value: "Backend Intern" },
    });
    fireEvent.change(screen.getByLabelText(/Số lượng tuyển/i), {
      target: { value: "4" },
    });

    fireEvent.click(screen.getAllByRole("button", { name: /Lưu nháp/i })[0]);

    await waitFor(() => {
      expect(createSpy).toHaveBeenCalledTimes(1);
    });

    const payload = createSpy.mock.calls[0][0];
    expect(payload.visibility).toBe("PRIVATE");
    expect(payload.quantity).toBe(4);
    expect(payload.preferredBatch).toBeUndefined();
    expect(payload.iocBatchId).toBeUndefined();
    expect(payload.assignedMentorId).toBeUndefined();
    expect(payload.enrolledCandidateIds).toBeUndefined();
  });

  it("submits a new HR private JD as a bilateral proposal awaiting Staff without early Job creation", async () => {
    const createJobSpy = vi.spyOn(hrJobsApi, "createJob");
    const createProposalSpy = vi
      .spyOn(internalProposalsApi, "createHrPrivateJdProposal")
      .mockResolvedValue({
        success: true,
        statusCode: 201,
        message: "Created",
        data: {
          id: "prop-hr-1",
          companyId: "comp-1",
          companyName: "Rikkei",
          title: "Thực tập Java 2 chiều",
          position: "Java Intern",
          status: "PENDING",
          createdByRole: "HR",
          awaitingParty: "STAFF",
          revisionCount: 0,
          createdAt: "2026-12-22T00:00:00Z",
          updatedAt: "2026-12-22T00:00:00Z",
          candidates: [],
          messages: [],
        },
        timestamp: new Date().toISOString(),
      });

    renderHrJobForm("/hr/jobs/new?visibility=PRIVATE&type=INTERNSHIP");

    fireEvent.change(screen.getByLabelText(/Tiêu đề tin tuyển dụng/i), {
      target: { value: "Thực tập Java 2 chiều" },
    });
    fireEvent.change(screen.getByLabelText(/Vị trí tuyển dụng/i), {
      target: { value: "Java Intern" },
    });

    // Sang bước 2 và chọn kỹ năng Java (mặc định là Bắt buộc)
    fireEvent.click(screen.getByRole("button", { name: /Tiếp tục: Kỹ năng yêu cầu/i }));
    await waitFor(() => {
      expect(screen.getByText("Java")).toBeInTheDocument();
    });
    fireEvent.click(screen.getByText("Java"));

    fireEvent.click(screen.getByRole("button", { name: /Gửi đề xuất JD tới Staff/i }));

    await waitFor(() => {
      expect(createProposalSpy).toHaveBeenCalledTimes(1);
    });
    expect(createJobSpy).not.toHaveBeenCalled();
    expect(createProposalSpy.mock.calls[0][0].title).toBe("Thực tập Java 2 chiều");
    expect(createProposalSpy.mock.calls[0][0].skills.some((s) => s.required)).toBe(true);
    await waitFor(() => {
      expect(screen.getByText("Đề xuất Thực tập Nội bộ HR")).toBeInTheDocument();
    });
  });

  it("blocks editing form and shows access error when loading another HR's private JD fails", async () => {
    vi.spyOn(hrJobsApi, "getJob").mockRejectedValue(new Error("Forbidden"));

    renderHrJobForm("/hr/jobs/private-job-other-hr/edit");

    expect(await screen.findByText("Không thể truy cập tin tuyển dụng")).toBeInTheDocument();
    expect(
      screen.getByText(/thuộc quyền quản lý của tài khoản HR khác/i)
    ).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Lưu thay đổi/i })).not.toBeInTheDocument();
  });

  it("locks editing inputs and hides submit buttons when JD status is EXPIRED", async () => {
    vi.spyOn(hrJobsApi, "getJob").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: {
        id: "job-expired-1",
        title: "Java Backend Đã Hết Hạn",
        position: "Backend Developer",
        level: "JUNIOR",
        type: "FULLTIME",
        quantity: 2,
        workMode: "ONSITE",
        deadline: "2026-01-01",
        status: "EXPIRED",
        visibility: "PUBLIC",
        skills: [],
        updatedAt: "2026-12-22T00:00:00Z",
      },
      timestamp: new Date().toISOString(),
    });

    renderHrJobForm("/hr/jobs/job-expired-1/edit");

    expect(await screen.findByText("Tin tuyển dụng đã hết hạn")).toBeInTheDocument();
    expect(screen.getByLabelText(/Tiêu đề tin tuyển dụng/i)).toBeDisabled();
    expect(screen.queryByRole("button", { name: /Lưu nháp/i })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Gửi duyệt/i })).not.toBeInTheDocument();
  });
});
