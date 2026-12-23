import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { StaffCompanyDetailPage } from "../StaffCompanyDetailPage";
import { staffCompaniesApi, type StaffCompanyDetail } from "../../../api/endpoints/staffCompanies.api";

vi.mock("../../../api/endpoints/staffCompanies.api", async () => {
  const actual = await vi.importActual<typeof import("../../../api/endpoints/staffCompanies.api")>(
    "../../../api/endpoints/staffCompanies.api"
  );
  return {
    ...actual,
    staffCompaniesApi: {
      ...actual.staffCompaniesApi,
      getById: vi.fn(),
    },
  };
});

function renderCompanyDetail(companyId = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa") {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={[`/staff/companies/${companyId}`]}>
        <Routes>
          <Route path="/staff/companies/:id" element={<StaffCompanyDetailPage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>
  );
}

const LOCKED_COMPANY: StaffCompanyDetail = {
  id: "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",
  name: "Base.vn SaaS Enterprise",
  taxCode: "0107519468",
  industry: "Phần mềm Quản trị SaaS",
  size: "51-200",
  address: "Hà Nội",
  city: "Hà Nội",
  website: "https://base.vn",
  logoUrl: null,
  description: null,
  status: "LOCKED",
  createdAt: "2026-10-21T12:52:00Z",
  updatedAt: "2026-12-07T11:11:00Z",
  hrAccounts: [
    {
      id: "hr-1",
      fullName: "Lê Tuyển Dụng",
      email: "vothuong07011998@gmail.com",
      status: "LOCKED",
      lockedReason: "[COMPANY_LOCK] Doanh nghiệp đang bị khóa",
      lockedAt: "2026-12-07T11:12:00Z",
      createdAt: "2026-12-07T11:11:00Z",
    },
  ],
};

describe("StaffCompanyDetailPage company-HR lock guards", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it("disables adding or unlocking individual HR accounts when company is LOCKED", async () => {
    vi.mocked(staffCompaniesApi.getById).mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: LOCKED_COMPANY,
      timestamp: "2026-12-23T08:00:00Z",
    });

    renderCompanyDetail();

    expect(await screen.findByText("Base.vn SaaS Enterprise")).toBeInTheDocument();
    expect(
      screen.getByText(/Doanh nghiệp đang bị khóa\. Không thể thêm tài khoản HR mới/i)
    ).toBeInTheDocument();

    expect(screen.getByRole("button", { name: /Thêm tài khoản HR/i })).toBeDisabled();
    expect(screen.getByRole("button", { name: /^Mở khóa$/i })).toBeDisabled();
    expect(screen.getByRole("button", { name: /Mở khóa doanh nghiệp/i })).toBeEnabled();
  });

  it("enables adding and unlocking HR accounts when company is ACTIVE", async () => {
    vi.mocked(staffCompaniesApi.getById).mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      timestamp: "2026-12-23T08:00:00Z",
      data: {
        ...LOCKED_COMPANY,
        status: "ACTIVE",
        hrAccounts: [
          {
            ...LOCKED_COMPANY.hrAccounts[0],
            status: "LOCKED",
            lockedReason: "Khóa cá nhân",
          },
        ],
      },
    });

    renderCompanyDetail();

    expect(await screen.findByText("Base.vn SaaS Enterprise")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /Thêm tài khoản HR/i })).toBeEnabled();
    expect(screen.getByRole("button", { name: /^Mở khóa$/i })).toBeEnabled();
  });
});
