import {
  BadgeDollarSign,
  CalendarClock,
  ClipboardCheck,
  FileText,
  Lock,
  MapPin,
  ShieldCheck,
  Sparkles,
  UserCheck,
  Users,
} from "lucide-react";
import type { ProposalResponse } from "../../api/endpoints/internalProposals.api";
import {
  formatDate,
  formatSalaryVND,
  getJobLevelLabel,
  getWorkModeLabel,
} from "../../utils/jobLabels";
import { cn } from "../../utils/cn";

interface ProposalDetailsSummaryProps {
  proposal: ProposalResponse;
  showCompanyAndHr?: boolean;
  showInternship?: boolean;
  showJd?: boolean;
  highlightReadOnlyInternship?: boolean;
}

export function ProposalDetailsSummary({
  proposal,
  showCompanyAndHr = false,
  showInternship = true,
  showJd = true,
  highlightReadOnlyInternship = false,
}: ProposalDetailsSummaryProps) {
  const draft = proposal.jdDraft;
  const displaySalaryMin = draft?.salaryMin ?? proposal.salaryMin;
  const displaySalaryMax = draft?.salaryMax ?? proposal.salaryMax;

  return (
    <div className="space-y-3">
      {showCompanyAndHr && (
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 rounded-xl border border-slate-200 bg-slate-50 p-3.5 text-xs">
          <div>
            <span className="text-slate-500">Doanh nghiệp:</span>
            <p className="font-semibold text-slate-900 mt-0.5">{proposal.companyName}</p>
          </div>
          <div>
            <span className="text-slate-500">HR tiếp nhận:</span>
            <p className="font-semibold text-slate-900 mt-0.5">
              {proposal.targetHrName || proposal.targetHrEmail || "HR doanh nghiệp"}
              {proposal.targetHrName && proposal.targetHrEmail ? ` (${proposal.targetHrEmail})` : ""}
            </p>
          </div>
        </div>
      )}

      {showInternship && (
        <div className="rounded-xl border border-indigo-200 bg-indigo-50/50 p-3.5 space-y-2.5 text-xs">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex items-center gap-1.5 font-bold text-indigo-950">
              <ShieldCheck className="h-4 w-4 text-indigo-600" />
              <span>Thông tin Khóa thực tập IOC</span>
            </div>
            {highlightReadOnlyInternship && (
              <span className="inline-flex items-center gap-1 rounded-full border border-indigo-200 bg-white px-2.5 py-0.5 text-[11px] font-semibold text-indigo-700">
                <Lock className="h-3 w-3" />
                Chỉ xem — do Staff thiết lập
              </span>
            )}
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-3 gap-2.5">
            <div>
              <span className="text-slate-500">Đợt thực tập IOC:</span>
              <p className="font-semibold text-indigo-900 mt-0.5">
                {proposal.iocBatchId ? (
                  <>
                    {proposal.iocBatchName || proposal.iocBatchId}
                    {proposal.iocBatchName && proposal.iocBatchName !== proposal.iocBatchId
                      ? ` (${proposal.iocBatchId})`
                      : ""}
                    {proposal.durationWeeks ? ` • ${proposal.durationWeeks} tuần` : ""}
                  </>
                ) : (
                  <span className="italic font-normal text-slate-500">Chờ Staff chọn đợt IOC</span>
                )}
              </p>
            </div>

            <div>
              <span className="text-slate-500 flex items-center gap-1">
                <UserCheck className="h-3.5 w-3.5 text-indigo-600" />
                Giảng viên / Mentor:
              </span>
              <p className="font-semibold text-slate-900 mt-0.5">
                {proposal.mentorName || proposal.mentorEmail ? (
                  <>
                    {proposal.mentorName || proposal.mentorEmail}
                    {proposal.mentorName && proposal.mentorEmail ? ` (${proposal.mentorEmail})` : ""}
                  </>
                ) : (
                  <span className="italic font-normal text-slate-500">Chờ Staff phân công</span>
                )}
              </p>
            </div>

            <div>
              <span className="text-slate-500 flex items-center gap-1">
                <ClipboardCheck className="h-3.5 w-3.5 text-indigo-600" />
                Mẫu đánh giá:
              </span>
              <p className="font-semibold text-slate-900 mt-0.5">
                {proposal.evaluationTemplateName || (
                  <span className="italic font-normal text-slate-500">Không áp dụng / Tự chọn</span>
                )}
              </p>
            </div>
          </div>

          <div>
            <span className="text-slate-500 flex items-center gap-1 mb-1">
              <Users className="h-3.5 w-3.5 text-indigo-600" />
              Danh sách ứng viên tham gia ({proposal.candidates.length}):
            </span>
            {proposal.candidates.length > 0 ? (
              <div className="flex flex-wrap gap-1.5">
                {proposal.candidates.map((c) => (
                  <span
                    key={c.userId}
                    className="inline-flex items-center gap-1 rounded-md border border-indigo-200 bg-white px-2.5 py-1 text-[11px] font-medium text-slate-800"
                  >
                    <strong>{c.candidateName || c.candidateEmail || c.userId.slice(0, 8)}</strong>
                    {c.candidateName && c.candidateEmail ? (
                      <span className="text-slate-500">({c.candidateEmail})</span>
                    ) : null}
                  </span>
                ))}
              </div>
            ) : (
              <p className="italic text-slate-500">Chờ Staff chọn danh sách ứng viên</p>
            )}
          </div>
        </div>
      )}

      {showJd && (
        <div className="rounded-xl border border-slate-200 bg-white p-3.5 space-y-2.5 text-xs">
          <div className="flex items-center gap-1.5 font-bold text-slate-900">
            <FileText className="h-4 w-4 text-primary" />
            <span>Thông tin JD Thực tập Nội bộ</span>
          </div>

          {!draft ? (
            <p className="italic text-slate-500">
              Chưa có nội dung JD — đang chờ HR kiểm tra và tạo JD.
            </p>
          ) : (
            <div className="space-y-2.5">
              <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-2.5">
                <div>
                  <span className="text-slate-500">Tiêu đề JD:</span>
                  <p className="font-semibold text-slate-900 mt-0.5">{draft.title || "—"}</p>
                </div>
                <div>
                  <span className="text-slate-500">Vị trí &amp; Cấp bậc:</span>
                  <p className="font-semibold text-slate-900 mt-0.5">
                    {draft.position || "—"}
                    {draft.level ? ` • ${getJobLevelLabel(draft.level)}` : ""}
                  </p>
                </div>
                <div>
                  <span className="text-slate-500">Số lượng &amp; Hình thức:</span>
                  <p className="font-semibold text-slate-900 mt-0.5">
                    {draft.quantity ?? 1} vị trí
                    {draft.workMode ? ` • ${getWorkModeLabel(draft.workMode)}` : ""}
                  </p>
                </div>
                <div>
                  <span className="text-slate-500 flex items-center gap-1">
                    <MapPin className="h-3.5 w-3.5 text-slate-400" />
                    Địa điểm làm việc:
                  </span>
                  <p className="font-medium text-slate-800 mt-0.5">
                    {[draft.address, draft.city].filter(Boolean).join(", ") || "Chưa cập nhật"}
                  </p>
                </div>
                <div>
                  <span className="text-slate-500 flex items-center gap-1">
                    <BadgeDollarSign className="h-3.5 w-3.5 text-emerald-600" />
                    Mức lương / Trợ cấp:
                  </span>
                  <p className="font-semibold text-emerald-700 mt-0.5">
                    {formatSalaryVND(displaySalaryMin, displaySalaryMax)}
                  </p>
                </div>
                <div>
                  <span className="text-slate-500 flex items-center gap-1">
                    <CalendarClock className="h-3.5 w-3.5 text-slate-400" />
                    Hạn nộp hồ sơ:
                  </span>
                  <p className="font-semibold text-slate-900 mt-0.5">
                    {draft.deadline ? formatDate(draft.deadline) : "—"}
                  </p>
                </div>
              </div>

              {(draft.description || draft.requirements || draft.benefits) && (
                <div className="space-y-1.5 rounded-lg border border-slate-100 bg-slate-50 p-2.5">
                  {draft.description && (
                    <div>
                      <span className="font-semibold text-slate-700">Mô tả công việc: </span>
                      <span className="text-slate-600 whitespace-pre-line">{draft.description}</span>
                    </div>
                  )}
                  {draft.requirements && (
                    <div>
                      <span className="font-semibold text-slate-700">Yêu cầu ứng viên: </span>
                      <span className="text-slate-600 whitespace-pre-line">{draft.requirements}</span>
                    </div>
                  )}
                  {draft.benefits && (
                    <div>
                      <span className="font-semibold text-slate-700">Phúc lợi &amp; Quyền lợi: </span>
                      <span className="text-slate-600 whitespace-pre-line">{draft.benefits}</span>
                    </div>
                  )}
                </div>
              )}

              <div>
                <span className="text-slate-500 flex items-center gap-1 mb-1">
                  <Sparkles className="h-3.5 w-3.5 text-amber-500" />
                  Kỹ năng yêu cầu ({draft.skills?.length ?? 0}):
                </span>
                {draft.skills && draft.skills.length > 0 ? (
                  <div className="flex flex-wrap gap-1.5">
                    {draft.skills.map((s) => (
                      <span
                        key={s.skillId}
                        className={cn(
                          "inline-flex items-center gap-1 rounded-full border px-2.5 py-0.5 text-[11px] font-medium",
                          s.required
                            ? "border-amber-200 bg-amber-50 text-amber-900"
                            : "border-slate-200 bg-slate-100 text-slate-700"
                        )}
                      >
                        <strong>{s.skillName || s.skillCode || s.skillId}</strong>
                        <span>({s.minScore}/100)</span>
                        <span className="opacity-75">• {s.required ? "Bắt buộc" : "Ưu tiên"}</span>
                      </span>
                    ))}
                  </div>
                ) : (
                  <p className="italic text-slate-500">Chưa có kỹ năng nào</p>
                )}
              </div>
            </div>
          )}
        </div>
      )}
    </div>
  );
}
