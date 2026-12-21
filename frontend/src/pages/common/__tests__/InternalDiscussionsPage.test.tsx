import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { describe, expect, it, vi, beforeEach } from "vitest";
import { InternalDiscussionsPage } from "../InternalDiscussionsPage";
import { internalProposalsApi } from "@/api/endpoints/internalProposals.api";
import type { ProposalResponse } from "@/api/endpoints/internalProposals.api";

vi.mock("@/api/endpoints/internalProposals.api", () => ({
  internalProposalsApi: {
    listMyDiscussions: vi.fn(),
    getProposalDetail: vi.fn(),
    postMessage: vi.fn(),
  },
}));

vi.mock("@/store/useAuthStore", () => ({
  useAuthStore: (selector?: (s: { user: { id: string; role: string; fullName: string } }) => unknown) => {
    const state = { user: { id: "staff-1", role: "STAFF", fullName: "Hoàng Thu Hà" } };
    return selector ? selector(state) : state;
  },
  normalizeRole: (r?: string) => (r || "").trim().toUpperCase(),
}));

const sampleProposals: ProposalResponse[] = [
  {
    id: "prop-1",
    mentorId: "mentor-1",
    mentorEmail: "mentor1@rikkeijobs.test",
    mentorName: "Phạm Minh Đức",
    companyId: "comp-1",
    companyName: "Công ty Cổ phần Rikkeisoft",
    title: "12",
    position: "Intern",
    iocBatchId: "1212",
    iocBatchName: "Đợt 1212",
    durationWeeks: 12,
    message: "JD nội bộ từ HR",
    status: "IN_DISCUSSION",
    createdJobId: "job-1",
    createdAt: "2026-12-17T08:00:00Z",
    updatedAt: "2026-12-21T08:00:00Z",
    createdByRole: "HR",
    candidates: [{ userId: "c1", candidateName: "Bùi Thị Khánh", candidateEmail: "c1@test.com" }],
    messages: [
      {
        id: "m1",
        senderId: "hr-1",
        senderRole: "HR",
        senderName: "HR Account One",
        content: "Nhờ Staff kiểm tra giúp lương JD 12",
        createdAt: "2026-12-21T08:00:00Z",
      },
    ],
  },
  {
    id: "prop-2",
    mentorId: "mentor-2",
    mentorEmail: "mentor2@rikkeijobs.test",
    mentorName: "Vũ Hoàng Nam",
    companyId: "comp-1",
    companyName: "Công ty Cổ phần Rikkeisoft",
    title: "henshin",
    position: "Frontend Intern",
    iocBatchId: "1212",
    iocBatchName: "Đợt 1212",
    durationWeeks: 8,
    message: "Trao đổi thực tập",
    status: "ACCEPTED",
    createdJobId: "job-2",
    createdAt: "2026-12-16T08:00:00Z",
    updatedAt: "2026-12-20T08:00:00Z",
    createdByRole: "MENTOR",
    candidates: [],
    messages: [],
  },
];

function renderHub() {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter>
        <InternalDiscussionsPage />
      </MemoryRouter>
    </QueryClientProvider>
  );
}

describe("InternalDiscussionsPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(internalProposalsApi.listMyDiscussions).mockResolvedValue({
      success: true,
      statusCode: 200,
      timestamp: "2026-12-21T09:00:00Z",
      message: "OK",
      data: sampleProposals,
    });
    vi.mocked(internalProposalsApi.getProposalDetail).mockImplementation(async (id) => ({
      success: true,
      statusCode: 200,
      timestamp: "2026-12-21T09:00:00Z",
      message: "OK",
      data: sampleProposals.find((p) => p.id === id)!,
    }));
    vi.mocked(internalProposalsApi.postMessage).mockResolvedValue({
      success: true,
      statusCode: 200,
      timestamp: "2026-12-21T09:00:00Z",
      message: "OK",
      data: {
        ...sampleProposals[0],
        messages: [
          ...sampleProposals[0].messages,
          {
            id: "m2",
            senderId: "staff-1",
            senderRole: "STAFF",
            senderName: "Hoàng Thu Hà",
            content: "Ok HR nhé",
            createdAt: "2026-12-21T09:00:00Z",
          },
        ],
      },
    });
  });

  it("renders Zalo-style thread list, filters by keyword, and sends messages", async () => {
    renderHub();

    expect(await screen.findByText("12")).toBeInTheDocument();
    expect(screen.getByText("henshin")).toBeInTheDocument();
    expect(await screen.findByText("Nhờ Staff kiểm tra giúp lương JD 12")).toBeInTheDocument();

    const searchInput = screen.getByPlaceholderText(/Tìm tên JD/i);
    fireEvent.change(searchInput, { target: { value: "henshin" } });
    expect(screen.getByText("henshin")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /HR → Staff/i })).not.toBeInTheDocument();

    fireEvent.change(searchInput, { target: { value: "" } });

    const chatInput = screen.getByPlaceholderText(/Nhập nội dung trao đổi/i);
    fireEvent.change(chatInput, { target: { value: "Ok HR nhé" } });
    fireEvent.click(screen.getByRole("button", { name: /Gửi/i }));

    await waitFor(() => {
      expect(internalProposalsApi.postMessage).toHaveBeenCalledWith("prop-1", "Ok HR nhé");
    });
  });
});
