import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { KanbanBoard } from "../KanbanBoard";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "../../ui/select";
import type { BoardResponse } from "@/api/endpoints/board.api";

vi.mock("sonner", () => ({
  toast: {
    success: vi.fn(),
    error: vi.fn(),
    info: vi.fn(),
  },
}));

const sampleBoardData: BoardResponse = {
  jobId: "job-1",
  jobTitle: "Thực tập sinh Backend",
  columns: [
    {
      status: "SUBMITTED",
      count: 2,
      items: [
        {
          applicationId: "app-1",
          candidateId: "cand-1",
          candidateName: "La Minh Khang",
          candidateEmail: "khang@test.vn",
          matchScore: 88,
          appliedAt: "2026-12-18T10:00:00Z",
          nextInterviewAt: null,
          cvId: "cv-1",
        },
        {
          applicationId: "app-2",
          candidateId: "cand-2",
          candidateName: "Khổng Thị Hà",
          candidateEmail: "ha@test.vn",
          matchScore: 55,
          appliedAt: "2026-12-19T10:00:00Z",
          nextInterviewAt: null,
          cvId: null,
        },
      ],
    },
  ],
};

function renderBoard() {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  return render(
    <QueryClientProvider client={client}>
      <KanbanBoard
        boardData={sampleBoardData}
        onCardClick={vi.fn()}
        selectedJobId="job-1"
      />
    </QueryClientProvider>
  );
}

describe("KanbanBoard filter & sort dropdown", () => {
  it("filters candidates with preset buttons and numeric match-score inputs", () => {
    renderBoard();

    expect(screen.getByText("La Minh Khang")).toBeInTheDocument();
    expect(screen.getByText("Khổng Thị Hà")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "≥ 70%" }));

    expect(screen.getByText("La Minh Khang")).toBeInTheDocument();
    expect(screen.queryByText("Khổng Thị Hà")).not.toBeInTheDocument();
    expect(screen.getByLabelText("Độ phù hợp từ (%)")).toHaveValue(70);

    fireEvent.click(screen.getByRole("button", { name: "Tất cả" }));
    expect(screen.getByText("Khổng Thị Hà")).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText("Độ phù hợp đến (%)"), { target: { value: "60" } });
    expect(screen.getByText("Khổng Thị Hà")).toBeInTheDocument();
    expect(screen.queryByText("La Minh Khang")).not.toBeInTheDocument();
  });

  it("shows localized Mặc định label immediately and toggles sort dropdown cleanly", () => {
    renderBoard();

    const sortTrigger = screen.getByRole("button", { name: "Sắp xếp ứng viên" });
    expect(sortTrigger).toHaveTextContent("Mặc định");
    expect(sortTrigger).not.toHaveTextContent("none");

    fireEvent.click(sortTrigger);

    const listbox = screen.getByRole("listbox");
    expect(listbox).toBeVisible();
    expect(screen.getByRole("option", { name: "Độ phù hợp" })).toBeInTheDocument();
    expect(screen.getByRole("option", { name: "Ngày nộp" })).toBeInTheDocument();

    fireEvent.click(screen.getByRole("option", { name: "Độ phù hợp" }));
    expect(screen.queryByRole("listbox")).not.toBeInTheDocument();
    expect(sortTrigger).toHaveTextContent("Độ phù hợp");
  });

  it("Select resolves label eagerly before first open and toggles reliably on repeated clicks", () => {
    render(
      <Select value="none" onValueChange={vi.fn()}>
        <SelectTrigger aria-label="Test select">
          <SelectValue />
        </SelectTrigger>
        <SelectContent>
          <SelectItem value="none">Mặc định</SelectItem>
          <SelectItem value="date">Ngày nộp</SelectItem>
        </SelectContent>
      </Select>
    );

    const trigger = screen.getByRole("button", { name: "Test select" });
    expect(trigger).toHaveTextContent("Mặc định");
    expect(trigger).not.toHaveTextContent("none");

    fireEvent.click(trigger);
    expect(screen.getByRole("listbox")).toBeVisible();
    fireEvent.click(trigger);
    expect(screen.queryByRole("listbox")).not.toBeInTheDocument();
    fireEvent.click(trigger);
    expect(screen.getByRole("listbox")).toBeVisible();
  });
});
