import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import MentorTaskListPage from "../MentorTaskListPage";
import { evaluationApi, type MentorEvaluationTasksResponse } from "@/api/endpoints/evaluation.api";

vi.mock("@/api/endpoints/evaluation.api", async () => {
  const actual = await vi.importActual<typeof import("@/api/endpoints/evaluation.api")>(
    "@/api/endpoints/evaluation.api"
  );
  return {
    ...actual,
    evaluationApi: {
      ...actual.evaluationApi,
      getMentorEvaluationTasks: vi.fn(),
    },
  };
});

function renderPage() {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter>
        <MentorTaskListPage />
      </MemoryRouter>
    </QueryClientProvider>
  );
}

function getFutureDateInput(daysAhead = 30): string {
  const future = new Date(Date.now() + daysAhead * 24 * 60 * 60 * 1000);
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${future.getFullYear()}-${pad(future.getMonth() + 1)}-${pad(future.getDate())}`;
}

const SAMPLE_RESPONSE: MentorEvaluationTasksResponse = {
  batches: [
    { batchId: "1212", batchName: "Đợt 1212" },
    { batchId: "1213", batchName: "Đợt 1213" },
  ],
  remainingCount: 2,
  totalCount: 3,
  items: [
    {
      taskKey: "intern:1",
      evaluationId: null,
      templateId: "tpl-1",
      userId: "u-1",
      candidateName: "Khổng Thị Hà",
      candidateEmail: "ha@rikkeijobs.test",
      context: "INTERNSHIP",
      batchId: "1212",
      batchOrRoundName: "Đợt 1212",
      topicOrPosition: "Backend",
      interviewRoundId: null,
      deadline: getFutureDateInput(14),
      status: "PENDING",
      periodLabel: null,
      averageScore: null,
      overdue: false,
      internshipStatus: "COMPLETED",
    },
    {
      taskKey: "intern:2",
      evaluationId: "ev-2",
      templateId: "tpl-1",
      userId: "u-2",
      candidateName: "Nguyễn Văn An",
      candidateEmail: "an@rikkeijobs.test",
      context: "INTERNSHIP",
      batchId: "1213",
      batchOrRoundName: "Đợt 1213",
      topicOrPosition: "Frontend",
      interviewRoundId: null,
      deadline: getFutureDateInput(30),
      status: "SUBMITTED",
      periodLabel: "Cuối kỳ",
      averageScore: 90,
      overdue: false,
      internshipStatus: "ACTIVE",
    },
    {
      taskKey: "round:3",
      evaluationId: "ev-3",
      templateId: "tpl-2",
      userId: "u-3",
      candidateName: "Trần Thị Bình",
      candidateEmail: "binh@rikkeijobs.test",
      context: "INTERVIEW",
      batchId: null,
      batchOrRoundName: "Vòng 1 - Kỹ thuật",
      topicOrPosition: null,
      interviewRoundId: "r-3",
      deadline: "2026-12-20",
      status: "SUBMITTED",
      periodLabel: null,
      averageScore: 76,
      overdue: false,
      internshipStatus: null,
    },
  ],
};

describe("MentorTaskListPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(evaluationApi.getMentorEvaluationTasks).mockImplementation(async (context) => {
      if (!context) return SAMPLE_RESPONSE;
      return {
        ...SAMPLE_RESPONSE,
        items: SAMPLE_RESPONSE.items.filter((i) => i.context === context),
      };
    });
  });

  it("renders Kỳ thực tập column with Vietnamese status labels and filters by Ended/Active/Score", async () => {
    renderPage();

    expect(await screen.findByText("Khổng Thị Hà")).toBeInTheDocument();
    expect(screen.getByText("Nguyễn Văn An")).toBeInTheDocument();
    expect(screen.getByText("Đã kết thúc")).toBeInTheDocument();
    expect(screen.getByText("Đang thực tập")).toBeInTheDocument();

    const internshipSelect = screen.getByLabelText("Lọc theo trạng thái kỳ thực tập");
    fireEvent.change(internshipSelect, { target: { value: "ENDED" } });
    expect(screen.getByText("Khổng Thị Hà")).toBeInTheDocument();
    expect(screen.queryByText("Nguyễn Văn An")).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: /Xóa bộ lọc/i }));
    expect(screen.getByText("Nguyễn Văn An")).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText("Lọc theo điểm trung bình"), {
      target: { value: "SCORED" },
    });
    expect(screen.getByText("Nguyễn Văn An")).toBeInTheDocument();
    expect(screen.queryByText("Khổng Thị Hà")).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: /Xóa bộ lọc/i }));
    fireEvent.change(screen.getByLabelText("Lọc theo trạng thái phiếu"), {
      target: { value: "PENDING" },
    });
    expect(screen.getByText("Khổng Thị Hà")).toBeInTheDocument();
    expect(screen.queryByText("Nguyễn Văn An")).not.toBeInTheDocument();
  });

  it("sorts rows when clicking table headers and supports HISTORY context filter", async () => {
    renderPage();
    expect(await screen.findByText("Khổng Thị Hà")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Ứng viên" }));
    const tbody = screen.getByRole("table").querySelector("tbody")!;
    const ascRows = within(tbody).getAllByRole("row");
    expect(within(ascRows[0]).getByText("Khổng Thị Hà")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Ứng viên" }));
    const descRows = within(tbody).getAllByRole("row");
    expect(within(descRows[0]).getByText("Nguyễn Văn An")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Lịch sử đã gửi" }));
    expect(await screen.findByText("Trần Thị Bình")).toBeInTheDocument();
    await waitFor(() => {
      expect(screen.getByLabelText("Lọc theo loại đánh giá")).toBeInTheDocument();
    });
    fireEvent.change(screen.getByLabelText("Lọc theo loại đánh giá"), {
      target: { value: "INTERVIEW" },
    });
    expect(screen.getByText("Trần Thị Bình")).toBeInTheDocument();
    expect(screen.queryByText("Nguyễn Văn An")).not.toBeInTheDocument();
  });
});
