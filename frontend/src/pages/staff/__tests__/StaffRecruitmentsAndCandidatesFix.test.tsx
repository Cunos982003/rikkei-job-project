import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { StaffRecruitmentsPage } from "../StaffRecruitmentsPage";
import { StaffCandidatesPage } from "../StaffCandidatesPage";
import { recruitmentApi } from "../../../api/endpoints/recruitment.api";
import { staffJobsApi } from "../../../api/endpoints/staffJobs.api";
import { staffCompaniesApi } from "../../../api/endpoints/staffCompanies.api";
import { profileApi } from "../../../api/endpoints/profile.api";

vi.mock("../../../api/endpoints/recruitment.api", async () => {
  const actual = await vi.importActual<typeof import("../../../api/endpoints/recruitment.api")>(
    "../../../api/endpoints/recruitment.api"
  );
  return {
    ...actual,
    recruitmentApi: {
      ...actual.recruitmentApi,
      listForStaff: vi.fn(),
    },
  };
});

vi.mock("../../../api/endpoints/staffJobs.api", async () => {
  const actual = await vi.importActual<typeof import("../../../api/endpoints/staffJobs.api")>(
    "../../../api/endpoints/staffJobs.api"
  );
  return {
    ...actual,
    staffJobsApi: {
      ...actual.staffJobsApi,
      getStaffJobs: vi.fn(),
    },
  };
});

vi.mock("../../../api/endpoints/staffCompanies.api", async () => {
  const actual = await vi.importActual<typeof import("../../../api/endpoints/staffCompanies.api")>(
    "../../../api/endpoints/staffCompanies.api"
  );
  return {
    ...actual,
    staffCompaniesApi: {
      ...actual.staffCompaniesApi,
      list: vi.fn(),
    },
  };
});

vi.mock("../../../api/endpoints/profile.api", async () => {
  const actual = await vi.importActual<typeof import("../../../api/endpoints/profile.api")>(
    "../../../api/endpoints/profile.api"
  );
  return {
    ...actual,
    profileApi: {
      ...actual.profileApi,
      getStaffProfileReviews: vi.fn(),
    },
  };
});

function createClient() {
  return new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
}

describe("StaffRecruitmentsPage JD dropdown & ID prefix filter", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(recruitmentApi.listForStaff).mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "2026-12-23T09:00:00Z",
      data: {
        content: [
          {
            id: "rec-11111111-2222-3333-4444-555566667777",
            jobId: "d0001111-2222-4333-8444-555566667777",
            candidateEmail: "candidate@rikkei.test",
            status: "SUBMITTED",
            createdAt: "2026-12-20T10:00:00Z",
          },
        ],
        totalElements: 1,
        totalPages: 1,
        number: 0,
        size: 20,
      },
    } as never);
    vi.mocked(staffJobsApi.getStaffJobs).mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "2026-12-23T09:00:00Z",
      data: {
        items: [
          {
            id: "d0001111-2222-4333-8444-555566667777",
            companyId: "comp-1111-2222-3333-4444-555566667777",
            companyName: "RikkeiSoft",
            title: "Backend Java Fresher",
          },
        ],
        pagination: { page: 0, size: 200, totalElements: 1, totalPages: 1 },
      },
    } as never);
    vi.mocked(staffCompaniesApi.list).mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "2026-12-23T09:00:00Z",
      data: {
        items: [
          {
            id: "comp-1111-2222-3333-4444-555566667777",
            name: "RikkeiSoft",
            status: "ACTIVE",
          },
        ],
        pagination: { page: 0, size: 200, totalElements: 1, totalPages: 1 },
      },
    } as never);
  });

  it("supports selecting JD by name from dropdown and submitting short ID prefix", async () => {
    render(
      <QueryClientProvider client={createClient()}>
        <MemoryRouter initialEntries={["/staff/recruitments"]}>
          <Routes>
            <Route path="/staff/recruitments" element={<StaffRecruitmentsPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>
    );

    const jobSelect = await screen.findByLabelText("Chọn tin tuyển dụng theo tên");
    await waitFor(() => {
      expect(screen.getByText(/Backend Java Fresher — RikkeiSoft/)).toBeInTheDocument();
    });

    fireEvent.change(jobSelect, { target: { value: "d0001111-2222-4333-8444-555566667777" } });
    await waitFor(() => {
      expect(recruitmentApi.listForStaff).toHaveBeenCalledWith(
        expect.objectContaining({
          jobId: "d0001111-2222-4333-8444-555566667777",
          page: 0,
        })
      );
    });

    const jobInput = screen.getByPlaceholderText("Hoặc nhập tiền tố / UUID JD (vd: d000)...");
    fireEvent.change(jobInput, { target: { value: "d000" } });
    fireEvent.click(screen.getByRole("button", { name: "Áp dụng" }));

    await waitFor(() => {
      expect(recruitmentApi.listForStaff).toHaveBeenCalledWith(
        expect.objectContaining({
          jobId: "d000",
          page: 0,
        })
      );
    });
  });
});

describe("StaffCandidatesPage search debounce & focus retention", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.useFakeTimers();
    vi.mocked(profileApi.getStaffProfileReviews).mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "2026-12-23T09:00:00Z",
      data: {
        items: [],
        pagination: { page: 0, size: 10, totalElements: 0, totalPages: 0 },
      },
    } as never);
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it("debounces search input without disabling input or querying immediately on first character", async () => {
    render(
      <QueryClientProvider client={createClient()}>
        <MemoryRouter initialEntries={["/staff/candidates"]}>
          <Routes>
            <Route path="/staff/candidates" element={<StaffCandidatesPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>
    );

    const searchInput = screen.getByPlaceholderText("Tìm theo tên hoặc email...") as HTMLInputElement;
    searchInput.focus();
    expect(document.activeElement).toBe(searchInput);

    // Gõ từng ký tự nhanh liên tiếp: không gửi request ngay trên ký tự đầu tiên và không bị disabled/blur
    fireEvent.change(searchInput, { target: { value: "q" } });
    expect(searchInput.disabled).toBe(false);
    expect(document.activeElement).toBe(searchInput);
    expect(searchInput.value).toBe("q");

    fireEvent.change(searchInput, { target: { value: "quach" } });
    expect(searchInput.value).toBe("quach");

    // Chưa hết 350ms -> chưa gọi search với "q" hay "quach"
    expect(profileApi.getStaffProfileReviews).not.toHaveBeenCalledWith(
      expect.objectContaining({ q: "q" })
    );

    await act(async () => {
      vi.advanceTimersByTime(360);
    });

    expect(profileApi.getStaffProfileReviews).toHaveBeenCalledWith(
      expect.objectContaining({ q: "quach" })
    );
    expect(searchInput.disabled).toBe(false);
  });
});
