import { describe, it, expect, vi, beforeEach } from "vitest";
import { render, screen, fireEvent, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { AxiosError, AxiosHeaders } from "axios";
import { SendOfferForm } from "../SendOfferForm";
import { offersApi } from "@/api/endpoints/offers.api";
import { toast } from "sonner";

vi.mock("@/api/endpoints/offers.api", () => ({
  offersApi: {
    sendOffer: vi.fn(),
  },
}));

vi.mock("sonner", () => ({
  toast: {
    success: vi.fn(),
    error: vi.fn(),
  },
}));

function renderSendOfferForm() {
  const queryClient = new QueryClient({
    defaultOptions: {
      queries: { retry: false },
      mutations: { retry: false },
    },
  });
  return render(
    <QueryClientProvider client={queryClient}>
      <SendOfferForm applicationId="app-1" jobId="job-1" />
    </QueryClientProvider>
  );
}

describe("SendOfferForm", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it("does not duplicate toast.error when Axios error is already handled by global interceptor", async () => {
    const axiosErr = new AxiosError(
      "Request failed with status code 400",
      "ERR_BAD_REQUEST",
      { headers: new AxiosHeaders() },
      null,
      {
        status: 400,
        statusText: "Bad Request",
        headers: {},
        config: { headers: new AxiosHeaders() },
        data: {
          message: "Tất cả vòng phỏng vấn phải có kết quả và vòng cuối cùng phải PASS trước khi gửi offer",
        },
      }
    );
    vi.mocked(offersApi.sendOffer).mockRejectedValueOnce(axiosErr);

    renderSendOfferForm();

    fireEvent.change(screen.getByPlaceholderText(/Java Backend Developer/i), {
      target: { value: "Backend Engineer" },
    });
    fireEvent.change(screen.getByPlaceholderText(/18000000/i), {
      target: { value: "25000000" },
    });
    fireEvent.change(screen.getByPlaceholderText(/Tầng 21/i), {
      target: { value: "Hà Nội" },
    });

    const dateInputs = document.querySelectorAll('input[type="date"], input[type="datetime-local"]');
    fireEvent.change(dateInputs[0], { target: { value: "2026-12-31" } });
    fireEvent.change(dateInputs[1], { target: { value: "2026-12-31T10:00" } });

    fireEvent.submit(screen.getByRole("button", { name: /Gửi thư mời nhận việc/i }).closest("form")!);

    await waitFor(() => {
      expect(offersApi.sendOffer).toHaveBeenCalledTimes(1);
    });
    expect(toast.error).not.toHaveBeenCalled();
  });

  it("shows toast.error in onError when silentError is true", async () => {
    const axiosErr = new AxiosError(
      "Request failed with status code 400",
      "ERR_BAD_REQUEST",
      { headers: new AxiosHeaders(), silentError: true } as never,
      null,
      {
        status: 400,
        statusText: "Bad Request",
        headers: {},
        config: { headers: new AxiosHeaders() },
        data: {
          message: "Vòng cuối cùng phải PASS",
        },
      }
    );
    vi.mocked(offersApi.sendOffer).mockRejectedValueOnce(axiosErr);

    renderSendOfferForm();

    fireEvent.change(screen.getByPlaceholderText(/Java Backend Developer/i), {
      target: { value: "Backend Engineer" },
    });
    fireEvent.change(screen.getByPlaceholderText(/18000000/i), {
      target: { value: "25000000" },
    });
    fireEvent.change(screen.getByPlaceholderText(/Tầng 21/i), {
      target: { value: "Hà Nội" },
    });

    const dateInputs = document.querySelectorAll('input[type="date"], input[type="datetime-local"]');
    fireEvent.change(dateInputs[0], { target: { value: "2026-12-31" } });
    fireEvent.change(dateInputs[1], { target: { value: "2026-12-31T10:00" } });

    fireEvent.submit(screen.getByRole("button", { name: /Gửi thư mời nhận việc/i }).closest("form")!);

    await waitFor(() => {
      expect(toast.error).toHaveBeenCalledTimes(1);
    });
  });
});
