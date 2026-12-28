import { describe, it, expect, vi, beforeEach } from "vitest";
import { render, screen, fireEvent, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter } from "react-router-dom";
import { CandidateContactRequestsPage } from "../CandidateContactRequestsPage";
import { StaffContactRequestsPage } from "../../staff/StaffContactRequestsPage";
import { contactApi } from "@/api/endpoints/contact.api";
import { GlobalConfirmModal } from "@/components/common/GlobalConfirmModal";

vi.mock("@/api/endpoints/contact.api", () => ({
  contactApi: {
    getMyContactRequests: vi.fn(),
    approveMyContactRequest: vi.fn(),
    rejectMyContactRequest: vi.fn(),
    getContactRequests: vi.fn(),
  },
}));

function wrap(ui: React.ReactNode) {
  const qc = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  return (
    <QueryClientProvider client={qc}>
      <MemoryRouter>
        {ui}
        <GlobalConfirmModal />
      </MemoryRouter>
    </QueryClientProvider>
  );
}

describe("Contact Request Candidate Approval & Staff Read-Only Audit", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it("allows candidate to approve and reject contact requests", async () => {
    vi.mocked(contactApi.getMyContactRequests).mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: [
        {
          id: "req-1",
          companyId: "comp-1",
          companyName: "Rikkeisoft",
          hrId: "hr-1",
          hrName: "Nguyễn HR",
          hrEmail: "hr@rikkeisoft.com",
          userId: "cand-1",
          reason: "Mời trao đổi vị trí Java Backend",
          status: "PENDING",
          createdAt: "2026-12-28T08:00:00Z",
          updatedAt: "2026-12-28T08:00:00Z",
        },
        {
          id: "req-2",
          companyId: "comp-2",
          companyName: "FPT Software",
          hrId: "hr-2",
          hrName: "Trần HR",
          hrEmail: "hr2@fpt.com",
          userId: "cand-1",
          reason: "Cơ hội Fullstack",
          status: "PENDING",
          createdAt: "2026-12-28T07:00:00Z",
          updatedAt: "2026-12-28T07:00:00Z",
        },
      ],
    });
    vi.mocked(contactApi.approveMyContactRequest).mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: {} as never,
    });
    vi.mocked(contactApi.rejectMyContactRequest).mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: {} as never,
    });

    render(wrap(<CandidateContactRequestsPage />));

    expect(await screen.findByText("Rikkeisoft")).toBeInTheDocument();
    expect(screen.getByText("FPT Software")).toBeInTheDocument();

    const approveButtons = screen.getAllByRole("button", { name: /^Chấp thuận$/i });
    fireEvent.click(approveButtons[0]);

    await screen.findByText(/Chấp thuận mở thông tin liên hệ/i);
    const modalConfirmBtn = screen.getAllByRole("button", { name: /^Chấp thuận$/i }).at(-1)!;
    fireEvent.click(modalConfirmBtn);

    await waitFor(() => {
      expect(contactApi.approveMyContactRequest).toHaveBeenCalledWith("req-1");
    });

    const rejectButtons = screen.getAllByRole("button", { name: /^Từ chối$/i });
    fireEvent.click(rejectButtons[1]);

    const reasonBox = await screen.findByPlaceholderText(/Hiện tại mình chưa có nhu cầu/i);
    fireEvent.change(reasonBox, { target: { value: "Chưa có nhu cầu chuyển việc" } });
    fireEvent.click(screen.getByRole("button", { name: /Xác nhận từ chối/i }));

    await waitFor(() => {
      expect(contactApi.rejectMyContactRequest).toHaveBeenCalledWith(
        "req-2",
        "Chưa có nhu cầu chuyển việc"
      );
    });
  });

  it("renders StaffContactRequestsPage in read-only mode without approve/reject actions", async () => {
    vi.mocked(contactApi.getContactRequests).mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "",
      data: [
        {
          id: "req-1",
          companyId: "comp-1",
          companyName: "Rikkeisoft",
          hrId: "hr-1",
          hrName: "Nguyễn HR",
          hrEmail: "hr@rikkeisoft.com",
          userId: "cand-1",
          candidateName: "Lý Thị Minh",
          candidateEmail: "minh@rikkei.test",
          reason: "Xem thông tin liên hệ",
          status: "PENDING",
          createdAt: "2026-12-28T08:00:00Z",
          updatedAt: "2026-12-28T08:00:00Z",
        },
      ],
    });

    render(wrap(<StaffContactRequestsPage />));

    expect(await screen.findByText("Lý Thị Minh")).toBeInTheDocument();
    expect(screen.getByText(/chế độ giám sát chỉ xem/i)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /^Duyệt$/i })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /^Từ chối$/i })).not.toBeInTheDocument();
  });
});
