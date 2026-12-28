import { describe, expect, it, vi, beforeEach } from "vitest";
import { act, renderHook } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";
import { useKanbanDragDrop } from "../useKanbanDragDrop";
import { boardApi, type BoardCard } from "@/api/endpoints/board.api";
import { toast } from "sonner";

vi.mock("sonner", () => ({
  toast: {
    error: vi.fn(),
    info: vi.fn(),
    success: vi.fn(),
  },
}));

const sampleCard: BoardCard = {
  applicationId: "app-1",
  candidateId: "cand-1",
  candidateName: "Nguyễn Văn A",
  candidateEmail: "a@rikkei.vn",
  matchScore: 88,
  appliedAt: "2026-12-20T08:00:00Z",
  nextInterviewAt: null,
  cvId: "cv-1",
};

describe("useKanbanDragDrop workflow guards", () => {
  let queryClient: QueryClient;
  let wrapper: ({ children }: { children: ReactNode }) => ReactNode;

  beforeEach(() => {
    queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
    });
    wrapper = ({ children }) => (
      <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>
    );
    vi.restoreAllMocks();
  });

  it("opens Send Offer flow instead of calling /transition when dragging INTERVIEW -> OFFER", () => {
    const transitionSpy = vi.spyOn(boardApi, "transitionStatus");
    const onRequestSendOffer = vi.fn();

    const { result } = renderHook(
      () => useKanbanDragDrop({ jobId: "job-1", onRequestSendOffer }),
      { wrapper }
    );

    act(() => {
      result.current.handleDragEnd("app-1", "INTERVIEW", "OFFER", sampleCard);
    });

    expect(onRequestSendOffer).toHaveBeenCalledWith(sampleCard);
    expect(transitionSpy).not.toHaveBeenCalled();
  });

  it("blocks disallowed jump transitions on the client before calling /transition", () => {
    const transitionSpy = vi.spyOn(boardApi, "transitionStatus");
    const errorSpy = vi.spyOn(toast, "error");

    const { result } = renderHook(
      () => useKanbanDragDrop({ jobId: "job-1" }),
      { wrapper }
    );

    act(() => {
      result.current.handleDragEnd("app-1", "SUBMITTED", "OFFER", sampleCard);
    });

    expect(transitionSpy).not.toHaveBeenCalled();
    expect(errorSpy).toHaveBeenCalledTimes(1);
  });

  it("calls /transition for valid transitions such as SUBMITTED -> SCREENING", async () => {
    const transitionSpy = vi
      .spyOn(boardApi, "transitionStatus")
      .mockResolvedValue({
        success: true,
        statusCode: 200,
        message: "OK",
        timestamp: new Date().toISOString(),
        data: { id: "app-1", status: "SCREENING" },
      });

    const { result } = renderHook(
      () => useKanbanDragDrop({ jobId: "job-1" }),
      { wrapper }
    );

    await act(async () => {
      result.current.handleDragEnd("app-1", "SUBMITTED", "SCREENING", sampleCard);
      await Promise.resolve();
    });

    expect(transitionSpy).toHaveBeenCalledWith("app-1", {
      toStatus: "SCREENING",
      reason: undefined,
    });
  });
});
