import { useState } from "react";
import { Phone, Calendar, Mail, Globe, MapPin, FileText } from "lucide-react";
import { QRCodeSVG } from "qrcode.react";
import { resolveAssetUrl } from "../../api/client";
import { toSafeExternalUrl } from "../../utils/jobSafety";
import type {
  ProfileHeader,
  SectionPreviewData,
  SectionType,
  EducationPreview,
  ProjectPreview,
  CertificatePreview,
  SkillPreview,
  InternshipPreview,
  BadgePreview,
  SummaryPreview,
} from "../../api/endpoints/profile.api";

const LEFT_COLUMN_SECTIONS = new Set<SectionType>(["EDUCATION", "SKILLS"]);

function hasSectionContent(section: SectionPreviewData): boolean {
  const { sectionType, data } = section;
  if (!data) return false;
  if (sectionType === "SUMMARY") {
    return Boolean((data as SummaryPreview).summary?.trim());
  }
  if (Array.isArray(data)) {
    return data.length > 0;
  }
  return Object.keys(data).length > 0;
}

function getInitials(name?: string): string {
  if (!name?.trim()) return "CV";
  const parts = name.trim().split(/\s+/);
  if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
  return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
}

export interface TopCVTemplateProps {
  title: string;
  targetPosition?: string;
  header?: ProfileHeader;
  sections: SectionPreviewData[];
  publicToken?: string;
  isPublic?: boolean;
  publicBaseUrl?: string;
  onSectionClick?: (sectionType: SectionType) => void;
  showEmptyPlaceholder?: boolean;
}

export function TopCVTemplate({
  title,
  targetPosition,
  header,
  sections,
  publicToken,
  isPublic = false,
  publicBaseUrl = typeof window !== "undefined" ? window.location.origin : "",
  onSectionClick,
  showEmptyPlaceholder = true,
}: TopCVTemplateProps) {
  const [failedAvatarSrc, setFailedAvatarSrc] = useState<string | null>(null);

  const sortedIncluded = [...sections]
    .filter((s) => s.included && hasSectionContent(s))
    .sort((a, b) => a.sortOrder - b.sortOrder);

  const leftSections = sortedIncluded.filter((s) => LEFT_COLUMN_SECTIONS.has(s.sectionType));
  const rightSections = sortedIncluded.filter((s) => !LEFT_COLUMN_SECTIONS.has(s.sectionType));

  const displayName = header?.fullName?.trim() || title || "Ứng viên Rikkei Jobs";
  const displayRole = targetPosition?.trim() || header?.headline?.trim() || "";
  const avatarSrc = header?.avatarUrl ? resolveAssetUrl(header.avatarUrl) : "";
  const avatarError = Boolean(avatarSrc && failedAvatarSrc === avatarSrc);
  const websiteLink = header?.githubUrl || header?.portfolioUrl || header?.linkedinUrl;
  const publicUrl = publicToken ? `${publicBaseUrl}/p/${publicToken}` : "";

  const sectionWrapperClass = () =>
    onSectionClick
      ? "group cursor-pointer rounded-md transition-all hover:ring-2 hover:ring-amber-300/60 p-1 -m-1"
      : "";

  return (
    <div
      className="w-[794px] min-h-[1123px] bg-white shadow-xl flex text-[#222222] font-sans overflow-hidden"
      style={{ boxSizing: "border-box" }}
    >
      {/* Left Sidebar (#463532) */}
      <aside className="w-[270px] shrink-0 bg-[#463532] text-white px-5 py-7 flex flex-col">
        {/* Circular Avatar */}
        <div className="flex justify-center mb-3.5">
          <div className="w-[112px] h-[112px] rounded-full border-[3px] border-[#D6CECC] bg-[#634D4A] overflow-hidden flex items-center justify-center shadow-md">
            {avatarSrc && !avatarError ? (
              <img
                src={avatarSrc}
                alt={displayName}
                className="w-full h-full object-cover"
                onError={() => setFailedAvatarSrc(avatarSrc)}
              />
            ) : (
              <span className="text-2xl font-bold text-white tracking-wider">
                {getInitials(displayName)}
              </span>
            )}
          </div>
        </div>

        {/* Name & Target Position */}
        <h1 className="text-[19px] font-bold text-center text-white leading-snug break-words">
          {displayName}
        </h1>
        {displayRole && (
          <p className="text-[13px] text-[#EDE6E4] text-center font-medium mt-1 break-words">
            {displayRole}
          </p>
        )}

        <div className="my-4 border-t border-[#7D6460]/70" />

        {/* Contact Info */}
        <div className="space-y-2.5 text-[11.5px] text-[#F5F0EF]">
          {header?.phone && (
            <div className="flex items-start gap-2.5">
              <Phone className="w-3.5 h-3.5 text-[#DACECB] shrink-0 mt-0.5" />
              <span className="break-all">{header.phone}</span>
            </div>
          )}
          {header?.dob && (
            <div className="flex items-start gap-2.5">
              <Calendar className="w-3.5 h-3.5 text-[#DACECB] shrink-0 mt-0.5" />
              <span>{header.dob}</span>
            </div>
          )}
          {header?.email && (
            <div className="flex items-start gap-2.5">
              <Mail className="w-3.5 h-3.5 text-[#DACECB] shrink-0 mt-0.5" />
              <span className="break-all">{header.email}</span>
            </div>
          )}
          {websiteLink && (
            <div className="flex items-start gap-2.5">
              <Globe className="w-3.5 h-3.5 text-[#DACECB] shrink-0 mt-0.5" />
              <span className="break-all">{websiteLink}</span>
            </div>
          )}
          {header?.address && (
            <div className="flex items-start gap-2.5">
              <MapPin className="w-3.5 h-3.5 text-[#DACECB] shrink-0 mt-0.5" />
              <span className="break-words">{header.address}</span>
            </div>
          )}
        </div>

        {/* Left Sidebar Sections: EDUCATION, SKILLS */}
        <div className="mt-6 space-y-6">
          {leftSections.map((section) => {
            if (section.sectionType === "EDUCATION") {
              const educations = (section.data as EducationPreview[]) || [];
              return (
                <div
                  key="EDUCATION"
                  className={sectionWrapperClass()}
                  onClick={() => onSectionClick?.("EDUCATION")}
                >
                  <div className="flex items-center gap-2 mb-3">
                    <span className="inline-block px-4 py-1 rounded-full bg-[#634D4A] text-white text-[12px] font-bold shrink-0">
                      Học vấn
                    </span>
                    <div className="flex-1 h-[1px] bg-[#7D6460]" />
                  </div>
                  <div className="space-y-3.5">
                    {educations.map((edu, idx) => (
                      <div key={edu.id || idx} className="space-y-0.5 text-[11.5px]">
                        {edu.major && (
                          <p className="font-bold text-white leading-snug">{edu.major}</p>
                        )}
                        {(edu.fromDate || edu.toDate) && (
                          <p className="font-semibold text-[#F5F0EF]">
                            {edu.fromDate || ""} - {edu.toDate || "Hiện tại"}
                          </p>
                        )}
                        {edu.school && <p className="text-[#E0D6D4]">{edu.school}</p>}
                        {edu.gpa && <p className="text-[#DACECB] text-[11px]">GPA: {edu.gpa}</p>}
                        {edu.note && <p className="text-[#DACECB] text-[11px]">{edu.note}</p>}
                      </div>
                    ))}
                  </div>
                </div>
              );
            }

            if (section.sectionType === "SKILLS") {
              const skills = (section.data as SkillPreview[]) || [];
              return (
                <div
                  key="SKILLS"
                  className={sectionWrapperClass()}
                  onClick={() => onSectionClick?.("SKILLS")}
                >
                  <div className="flex items-center gap-2 mb-3">
                    <span className="inline-block px-4 py-1 rounded-full bg-[#634D4A] text-white text-[12px] font-bold shrink-0">
                      Kỹ năng
                    </span>
                    <div className="flex-1 h-[1px] bg-[#7D6460]" />
                  </div>
                  <div className="space-y-2">
                    {skills.map((skill, idx) => {
                      const isVerified = skill.verificationStatus === "Đã xác thực" || skill.verifiedScore != null;
                      return (
                        <div key={skill.skillId || idx} className="text-[11.5px] leading-snug">
                          <div className="flex items-center justify-between gap-1.5">
                            <span className="font-bold text-white">{skill.skillName}</span>
                            <span
                              className={`text-[10px] px-1.5 py-0.5 rounded font-medium shrink-0 ${
                                isVerified
                                  ? "bg-emerald-500/25 text-emerald-200 border border-emerald-400/30"
                                  : "bg-[#634D4A] text-[#E0D6D4]"
                              }`}
                            >
                              {isVerified ? "Đã xác thực" : "Tự khai"}
                            </span>
                          </div>
                          {skill.level && (
                            <p className="text-[#DACECB] text-[11px]">{skill.level}</p>
                          )}
                        </div>
                      );
                    })}
                  </div>
                </div>
              );
            }
            return null;
          })}
        </div>
      </aside>

      {/* Right Main Column (White) */}
      <main className="flex-1 bg-white px-7 py-7 flex flex-col justify-between min-w-0">
        <div className="space-y-5">
          {rightSections.length === 0 && leftSections.length === 0 && showEmptyPlaceholder ? (
            <div className="text-center py-24 text-slate-400">
              <FileText className="w-12 h-12 mx-auto mb-3 text-slate-300" />
              <p className="text-sm font-medium text-slate-600">Chưa có nội dung CV được chọn</p>
              <p className="text-xs mt-1">
                Chọn các mục bên trái hoặc cập nhật hồ sơ cá nhân để hiển thị CV TopCV
              </p>
            </div>
          ) : (
            rightSections.map((section) => {
              if (section.sectionType === "SUMMARY") {
                const summary = (section.data as SummaryPreview)?.summary || "";
                const lines = summary
                  .split(/\r?\n/)
                  .map((l) => l.trim())
                  .filter(Boolean);
                return (
                  <section
                    key="SUMMARY"
                    className={sectionWrapperClass()}
                    onClick={() => onSectionClick?.("SUMMARY")}
                  >
                    <div className="flex items-center gap-3 mb-2.5">
                      <span className="inline-block px-4 py-1 rounded-full bg-[#55403E] text-white text-[13px] font-bold shrink-0">
                        Mục tiêu nghề nghiệp
                      </span>
                      <div className="flex-1 h-[1.5px] bg-[#55403E]/70" />
                    </div>
                    <div className="space-y-1.5 text-[12px] leading-relaxed text-[#2D2D2D]">
                      {lines.map((line, i) => (
                        <p key={i}>
                          {line.startsWith("•") || line.startsWith("-") ? line : `• ${line}`}
                        </p>
                      ))}
                    </div>
                  </section>
                );
              }

              if (section.sectionType === "INTERNSHIP") {
                const internships = (section.data as InternshipPreview[]) || [];
                return (
                  <section
                    key="INTERNSHIP"
                    className={sectionWrapperClass()}
                    onClick={() => onSectionClick?.("INTERNSHIP")}
                  >
                    <div className="flex items-center gap-3 mb-2.5">
                      <span className="inline-block px-4 py-1 rounded-full bg-[#55403E] text-white text-[13px] font-bold shrink-0">
                        Kinh nghiệm làm việc / Thực tập
                      </span>
                      <div className="flex-1 h-[1.5px] bg-[#55403E]/70" />
                    </div>
                    <div className="space-y-3.5">
                      {internships.map((intern, idx) => {
                        const heading = intern.topicName || intern.batchName || "Thực tập";
                        return (
                          <div key={intern.id || idx} className="text-[12px] space-y-1">
                            <div className="flex items-baseline justify-between gap-3">
                              <span className="font-bold text-[#222222] text-[12.5px]">{heading}</span>
                              {(intern.startDate || intern.endDate) && (
                                <span className="font-bold text-[#222222] text-[11.5px] shrink-0">
                                  {intern.startDate || ""} - {intern.endDate || "Hiện tại"}
                                </span>
                              )}
                            </div>
                            <div className="text-[#555555] text-[11.5px]">
                              {[
                                intern.batchName && intern.batchName !== heading ? intern.batchName : null,
                                intern.groupName ? `Nhóm: ${intern.groupName}` : null,
                                intern.finalScore ? `Điểm: ${intern.finalScore}` : null,
                              ]
                                .filter(Boolean)
                                .join(" • ")}
                            </div>
                            {intern.tasks && intern.tasks.length > 0 && (
                              <ul className="space-y-1 text-[#2D2D2D] leading-relaxed">
                                {intern.tasks.map((task, tIdx) => (
                                  <li key={tIdx}>
                                    • {task.title}
                                    {task.acceptedScore ? ` (Điểm: ${task.acceptedScore})` : ""}
                                  </li>
                                ))}
                              </ul>
                            )}
                          </div>
                        );
                      })}
                    </div>
                  </section>
                );
              }

              if (section.sectionType === "CERTIFICATES") {
                const certificates = (section.data as CertificatePreview[]) || [];
                return (
                  <section
                    key="CERTIFICATES"
                    className={sectionWrapperClass()}
                    onClick={() => onSectionClick?.("CERTIFICATES")}
                  >
                    <div className="flex items-center gap-3 mb-2.5">
                      <span className="inline-block px-4 py-1 rounded-full bg-[#55403E] text-white text-[13px] font-bold shrink-0">
                        Chứng chỉ
                      </span>
                      <div className="flex-1 h-[1.5px] bg-[#55403E]/70" />
                    </div>
                    <div className="space-y-2">
                      {certificates.map((cert, idx) => (
                        <div key={cert.id || idx} className="flex items-baseline gap-4 text-[12px]">
                          <span className="w-24 shrink-0 font-bold text-[#222222] text-[11.5px]">
                            {cert.issuedAt || ""}
                          </span>
                          <div className="flex-1 min-w-0">
                            <span className="font-bold text-[#222222]">{cert.name}</span>
                            {cert.issuer && (
                              <span className="text-[#555555]"> — {cert.issuer}</span>
                            )}
                          </div>
                        </div>
                      ))}
                    </div>
                  </section>
                );
              }

              if (section.sectionType === "BADGES") {
                const badges = (section.data as BadgePreview[]) || [];
                return (
                  <section
                    key="BADGES"
                    className={sectionWrapperClass()}
                    onClick={() => onSectionClick?.("BADGES")}
                  >
                    <div className="flex items-center gap-3 mb-2.5">
                      <span className="inline-block px-4 py-1 rounded-full bg-[#55403E] text-white text-[13px] font-bold shrink-0">
                        Huy hiệu
                      </span>
                      <div className="flex-1 h-[1.5px] bg-[#55403E]/70" />
                    </div>
                    <div className="space-y-2.5">
                      {badges.map((badge, idx) => {
                        const icon =
                          badge.icon && badge.icon !== "award" && badge.icon !== "check-circle"
                            ? badge.icon
                            : "🏅";
                        return (
                          <div key={badge.id || idx} className="flex items-baseline gap-4 text-[12px]">
                            <span className="w-24 shrink-0 font-bold text-[#222222] text-[11.5px]">
                              {badge.grantedAt || ""}
                            </span>
                            <div className="flex-1 min-w-0">
                              <p className="font-bold text-[#222222]">
                                <span className="mr-1.5">{icon}</span>
                                {badge.name}
                              </p>
                              {badge.description && (
                                <p className="text-[#4A4A4A] text-[11.5px] leading-relaxed mt-0.5">
                                  {badge.description}
                                </p>
                              )}
                            </div>
                          </div>
                        );
                      })}
                    </div>
                  </section>
                );
              }

              if (section.sectionType === "PROJECTS") {
                const projects = (section.data as ProjectPreview[]) || [];
                return (
                  <section
                    key="PROJECTS"
                    className={sectionWrapperClass()}
                    onClick={() => onSectionClick?.("PROJECTS")}
                  >
                    <div className="flex items-center gap-3 mb-2.5">
                      <span className="inline-block px-4 py-1 rounded-full bg-[#55403E] text-white text-[13px] font-bold shrink-0">
                        Dự án
                      </span>
                      <div className="flex-1 h-[1.5px] bg-[#55403E]/70" />
                    </div>
                    <div className="space-y-3.5">
                      {projects.map((proj, idx) => {
                        const roleHeading = proj.role || proj.name;
                        return (
                          <div key={proj.id || idx} className="text-[12px] space-y-1">
                            <div className="flex items-baseline justify-between gap-3">
                              <span className="font-bold text-[#222222] text-[12.5px]">
                                {roleHeading}
                              </span>
                              {(proj.startDate || proj.endDate) && (
                                <span className="font-bold text-[#222222] text-[11.5px] shrink-0">
                                  {proj.startDate || ""} - {proj.endDate || "Hiện tại"}
                                </span>
                              )}
                            </div>
                            {proj.name && proj.name !== roleHeading && (
                              <p className="font-semibold text-[#222222]">{proj.name}</p>
                            )}
                            {(() => {
                              const safeRepoUrl = toSafeExternalUrl(proj.repoUrl);
                              if (!safeRepoUrl) return null;
                              return (
                                <p className="text-[11.5px] break-all">
                                  <span className="font-semibold">Link Project: </span>
                                  <a
                                    href={safeRepoUrl}
                                    target="_blank"
                                    rel="noopener noreferrer"
                                    className="text-[#55403E] underline"
                                    onClick={(e) => e.stopPropagation()}
                                  >
                                    {proj.repoUrl}
                                  </a>
                                </p>
                              );
                            })()}
                            {(() => {
                              const safeDemoUrl = toSafeExternalUrl(proj.demoUrl);
                              if (!safeDemoUrl) return null;
                              return (
                                <p className="text-[11.5px] break-all">
                                  <span className="font-semibold">Demo: </span>
                                  <a
                                    href={safeDemoUrl}
                                    target="_blank"
                                    rel="noopener noreferrer"
                                    className="text-[#55403E] underline"
                                    onClick={(e) => e.stopPropagation()}
                                  >
                                    {proj.demoUrl}
                                  </a>
                                </p>
                              );
                            })()}
                            {proj.techStack && (
                              <p className="text-[11.5px]">
                                <span className="font-semibold">Công nghệ sử dụng: </span>
                                {proj.techStack}
                              </p>
                            )}
                            {proj.description && (
                              <div className="text-[#2D2D2D] leading-relaxed whitespace-pre-line">
                                <span className="font-semibold block">Mô tả dự án:</span>
                                {proj.description}
                              </div>
                            )}
                          </div>
                        );
                      })}
                    </div>
                  </section>
                );
              }
              return null;
            })
          )}
        </div>

        {/* Bottom QR Code & Brand Footer */}
        <div className="mt-8 pt-4 border-t border-slate-100 flex items-end justify-between gap-4">
          <span className="text-[11px] font-semibold text-slate-400">© rikkei-jobs</span>
          {publicUrl && (
            <div className="flex flex-col items-end gap-1">
              <div className="p-1.5 bg-white border border-slate-200 rounded-md shadow-2xs">
                <QRCodeSVG value={publicUrl} size={62} level="M" />
              </div>
              <span className="text-[10px] text-slate-500">
                {isPublic ? "Quét để xem CV PDF" : "QR (bật Công khai để chia sẻ)"}
              </span>
            </div>
          )}
        </div>
      </main>
    </div>
  );
}
