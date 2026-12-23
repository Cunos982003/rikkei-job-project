import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { HrCompanyPage } from "../HrCompanyPage";
import { HrJobsPage } from "../HrJobsPage";
import { companiesApi, type CompanyProfile } from "../../../api/endpoints/companies.api";
import { hrJobsApi } from "../../../api/endpoints/hrJobs.api";

vi.mock("../../../api/endpoints/companies.api", async () => {
  const actual = await vi.importActual<typeof import("../../../api/endpoints/companies.api")>(
    "../../../api/endpoints/companies.api"
  );
  return {
    ...actual,
    companiesApi: {
      ...actual.companiesApi,
      getMyCompany: vi.fn(),
      updateMyCompany: vi.fn(),
      uploadMyCompanyLogo: vi.fn(),
    },
  };
});

vi.mock("../../../api/endpoints/hrJobs.api", async () => {
  const actual = await vi.importActual<typeof import("../../../api/endpoints/hrJobs.api")>(
    "../../../api/endpoints/hrJobs.api"
  );
  return {
    ...actual,
    hrJobsApi: {
      ...actual.hrJobsApi,
      getMyJobs: vi.fn(),
    },
  };
});

const SAMPLE_COMPANY: CompanyProfile = {
  id: "comp-1",
  name: "Công ty Cổ phần Rikkeisoft",
  taxCode: "0105982765",
  industry: "Công nghệ thông tin",
  size: "1000+",
  address: "Tầng 21, Handico",
  city: "Hà Nội",
  website: "https://rikkeisoft.com",
  logoUrl: null,
  description: "Mô tả doanh nghiệp",
  status: "ACTIVE",
  createdAt: "2026-10-01T00:00:00Z",
  updatedAt: "2026-12-01T00:00:00Z",
};

function createClient() {
  return new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
}

describe("HrCompanyPage unified logo and profile save", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    Object.defineProperty(URL, "createObjectURL", {
      writable: true,
      value: vi.fn(() => "blob:preview-logo"),
    });
    Object.defineProperty(URL, "revokeObjectURL", {
      writable: true,
      value: vi.fn(),
    });
    vi.mocked(companiesApi.getMyCompany).mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "2026-12-23T09:00:00Z",
      data: SAMPLE_COMPANY,
    });
    vi.mocked(companiesApi.updateMyCompany).mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "2026-12-23T09:00:00Z",
      data: { ...SAMPLE_COMPANY, city: "Đà Nẵng" },
    });
    vi.mocked(companiesApi.uploadMyCompanyLogo).mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "2026-12-23T09:00:00Z",
      data: { logoUrl: "/uploads/logo-new.png", message: "OK" },
    });
  });

  it("enables Lưu hồ sơ and uploads logo when only a new logo is selected", async () => {
    const { container } = render(
      <QueryClientProvider client={createClient()}>
        <MemoryRouter>
          <HrCompanyPage />
        </MemoryRouter>
      </QueryClientProvider>
    );

    expect(await screen.findByDisplayValue("Công ty Cổ phần Rikkeisoft")).toBeInTheDocument();

    const saveBtn = screen.getByRole("button", { name: "Lưu hồ sơ" }) as HTMLButtonElement;
    expect(saveBtn.disabled).toBe(true);

    const fileInput = container.querySelector('input[type="file"]') as HTMLInputElement;
    const pngFile = new File(["fake-png"], "logo.png", { type: "image/png" });
    fireEvent.change(fileInput, { target: { files: [pngFile] } });

    expect(saveBtn.disabled).toBe(false);
    fireEvent.click(saveBtn);

    await waitFor(() => {
      expect(companiesApi.uploadMyCompanyLogo).toHaveBeenCalledWith(pngFile);
    });
    expect(companiesApi.updateMyCompany).not.toHaveBeenCalled();
  });

  it("saves both company fields and selected logo together when Lưu hồ sơ is clicked", async () => {
    const { container } = render(
      <QueryClientProvider client={createClient()}>
        <MemoryRouter>
          <HrCompanyPage />
        </MemoryRouter>
      </QueryClientProvider>
    );

    expect(await screen.findByDisplayValue("Công ty Cổ phần Rikkeisoft")).toBeInTheDocument();

    const fileInput = container.querySelector('input[type="file"]') as HTMLInputElement;
    const pngFile = new File(["fake-png"], "logo2.png", { type: "image/png" });
    fireEvent.change(screen.getByLabelText("Tỉnh/thành phố"), { target: { value: "Đà Nẵng" } });
    fireEvent.change(fileInput, { target: { files: [pngFile] } });

    const saveBtn = screen.getByRole("button", { name: "Lưu hồ sơ" }) as HTMLButtonElement;
    await waitFor(() => {
      expect(saveBtn.disabled).toBe(false);
    });
    fireEvent.click(saveBtn);

    await waitFor(() => {
      expect(companiesApi.updateMyCompany).toHaveBeenCalledTimes(1);
      expect(companiesApi.uploadMyCompanyLogo).toHaveBeenCalledWith(pngFile);
    });
  });
});

describe("HrJobsPage balanced rows", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(hrJobsApi.getMyJobs).mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "2026-12-23T09:00:00Z",
      data: {
        items: [
          {
            id: "job-pub-1",
            title: "Backend Java Junior",
            position: "Backend Developer",
            level: "JUNIOR",
            type: "FULLTIME",
            quantity: 2,
            city: "Hà Nội",
            deadline: "2027-01-22",
            status: "APPROVED",
            requiredSkillCount: 3,
            updatedAt: "2026-12-23T09:00:00Z",
            visibility: "PUBLIC",
          },
          {
            id: "job-priv-1",
            title: "Thực tập IOC",
            position: "Business Analyst",
            level: "INTERN",
            type: "INTERNSHIP",
            quantity: 3,
            deadline: "2027-01-16",
            status: "APPROVED",
            requiredSkillCount: 2,
            updatedAt: "2026-12-23T09:00:00Z",
            visibility: "PRIVATE",
            iocBatchId: "1212",
            assignedMentorName: "Phạm Minh Đức",
            enrolledCandidateCount: 3,
          },
        ],
        pagination: { page: 0, size: 10, totalElements: 2, totalPages: 1 },
      },
    } as never);
  });

  it("renders matching two-line badge summaries for both PUBLIC and PRIVATE jobs", async () => {
    render(
      <QueryClientProvider client={createClient()}>
        <MemoryRouter initialEntries={["/hr/jobs"]}>
          <Routes>
            <Route path="/hr/jobs" element={<HrJobsPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>
    );

    expect(await screen.findByText("Backend Java Junior")).toBeInTheDocument();
    const table = screen.getByRole("table");
    expect(within(table).getByText("Công khai")).toBeInTheDocument();
    expect(within(table).getByText("Nội bộ")).toBeInTheDocument();
    expect(within(table).getByText(/Hà Nội • Tuyển 2 • 3 KN/)).toBeInTheDocument();
    expect(within(table).getByText(/Mentor: Phạm Minh Đức • 3 UV/)).toBeInTheDocument();
  });
});
