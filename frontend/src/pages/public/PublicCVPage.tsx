import { useEffect, useMemo, useState } from "react";
import { useParams } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import {
  Loader2,
  FileText,
  Download,
  AlertCircle,
  CheckCircle2,
  ExternalLink,
  Copy,
  Check,
  Eye,
} from "lucide-react";
import {
  getPublicCV,
  getPublicCVPreview,
  downloadPublicPdf,
  profileApi,
} from "../../api/endpoints/profile.api";
import { InternshipBlock } from "../../features/profile/components/InternshipBlock";
import { candidateKeys } from "../../api/queryKeys";
import { Card, CardContent } from "../../components/common/Card";
import { Button } from "../../components/common/Button";
import { TopCVTemplate } from "../../components/cv/TopCVTemplate";
import { toast } from "sonner";

function sanitizePdfFilename(title?: string): string {
  const clean = (title || "CV").replace(/[\\/:*?"<>|]/g, "_").trim();
  return `${clean || "CV"}.pdf`;
}

export function PublicCVPage() {
  const { publicToken } = useParams<{ publicToken: string }>();
  const [viewMode, setViewMode] = useState<"pdf" | "web">("pdf");
  const [copied, setCopied] = useState(false);
  const [downloading, setDownloading] = useState(false);

  const { data, isLoading, isError } = useQuery({
    queryKey: candidateKeys.profile.cvs.public(publicToken!),
    queryFn: () => getPublicCV(publicToken!),
    enabled: Boolean(publicToken),
    retry: false,
  });

  const isPublicCvReady = Boolean(data?.data);

  const { data: previewData } = useQuery({
    queryKey: ["public", "cv", "preview", publicToken],
    queryFn: () => getPublicCVPreview(publicToken!),
    enabled: Boolean(publicToken && isPublicCvReady),
    retry: false,
  });

  const { data: publicInternshipsData } = useQuery({
    queryKey: ["public", "cv", "internships", publicToken],
    queryFn: () => profileApi.getPublicInternships(publicToken!),
    enabled: Boolean(publicToken && isPublicCvReady),
    retry: false,
  });
  const publicInternships = publicInternshipsData?.data ?? [];

  const {
    data: pdfBlob,
    isLoading: pdfLoading,
    isError: pdfError,
    refetch: refetchPdf,
  } = useQuery({
    queryKey: ["public", "cv", "pdf", publicToken],
    queryFn: async () => {
      const res = await downloadPublicPdf(publicToken!, {
        inline: true,
        baseUrl: window.location.origin,
      });
      return res.data;
    },
    enabled: Boolean(publicToken && isPublicCvReady),
    retry: 1,
    staleTime: 60 * 1000,
  });

  const pdfBlobUrl = useMemo(() => {
    if (!pdfBlob) return null;
    return window.URL.createObjectURL(pdfBlob);
  }, [pdfBlob]);

  useEffect(() => {
    return () => {
      if (pdfBlobUrl) {
        window.URL.revokeObjectURL(pdfBlobUrl);
      }
    };
  }, [pdfBlobUrl]);

  const handleDownloadPdf = async () => {
    if (!publicToken || !data?.data) return;
    setDownloading(true);
    try {
      const response = await downloadPublicPdf(publicToken, {
        inline: false,
        baseUrl: window.location.origin,
      });
      const blob = response.data;
      if (blob && blob instanceof Blob) {
        // Validate that the blob is a PDF by checking magic bytes
        if (blob.size > 0) {
          const reader = new FileReader();
          reader.onload = () => {
            const uint8Array = new Uint8Array(reader.result as ArrayBuffer);
            const isPdf = uint8Array.length >= 4 &&
              uint8Array[0] === 0x25 && // %
              uint8Array[1] === 0x50 && // P
              uint8Array[2] === 0x44 && // D
              uint8Array[3] === 0x46;   // F

            if (!isPdf) {
              console.error("Downloaded file is not a valid PDF. First bytes:",
                Array.from(uint8Array.slice(0, 8)).map(b => b.toString(16).padStart(2, '0')).join(' '));
              toast.error("File tải về không phải PDF hợp lệ. Vui lòng thử lại.");
              setDownloading(false);
              return;
            }

            const url = window.URL.createObjectURL(blob);
            const a = document.createElement("a");
            a.href = url;
            a.download = sanitizePdfFilename(data.data.title);
            document.body.appendChild(a);
            a.click();
            window.URL.revokeObjectURL(url);
            document.body.removeChild(a);
            toast.success("Đã tải file PDF");
            setDownloading(false);
          };
          reader.readAsArrayBuffer(blob.slice(0, 8));
        } else {
          toast.error("File PDF rỗng. Vui lòng thử lại.");
          setDownloading(false);
        }
      } else {
        console.error("Unexpected response format:", response);
        toast.error("Phản hồi từ máy chủ không đúng định dạng. Vui lòng thử lại.");
        setDownloading(false);
      }
    } catch {
      toast.error("Không thể tải file PDF");
      setDownloading(false);
    }
  };

  const handleCopyLink = async () => {
    try {
      await navigator.clipboard.writeText(window.location.href);
      setCopied(true);
      toast.success("Đã sao chép liên kết CV");
      setTimeout(() => setCopied(false), 2000);
    } catch {
      toast.error("Không thể sao chép liên kết");
    }
  };

  if (isLoading) {
    return (
      <div className="min-h-screen flex items-center justify-center bg-slate-100">
        <div className="text-center">
          <Loader2 className="h-12 w-12 animate-spin text-primary mx-auto mb-4" />
          <p className="text-muted text-sm">Đang tải CV...</p>
        </div>
      </div>
    );
  }

  if (isError || !data?.data) {
    return (
      <div className="min-h-screen flex items-center justify-center bg-slate-100 p-4">
        <Card className="max-w-md w-full">
          <CardContent className="py-12 text-center">
            <div className="mx-auto mb-4 p-4 rounded-full bg-rose-100 w-16 h-16 flex items-center justify-center">
              <AlertCircle className="h-8 w-8 text-rose-500" />
            </div>
            <h3 className="text-lg font-semibold text-foreground mb-2">Hồ sơ không công khai</h3>
            <p className="text-muted text-sm mb-6">
              CV này không tồn tại hoặc đang ở chế độ Riêng tư. Nếu bạn là chủ sở hữu, hãy bật &quot;Công khai (QR)&quot; trong mục Quản lý CV.
            </p>
            <a href="/" className="text-primary hover:underline text-sm font-medium">
              ← Quay về trang chủ
            </a>
          </CardContent>
        </Card>
      </div>
    );
  }

  const cv = data.data;
  const directInlinePdfUrl = `/api/v1/profiles/public/${publicToken}/pdf?inline=true`;

  return (
    <div className="min-h-screen bg-slate-100 py-6 px-4">
      <div className="max-w-5xl mx-auto space-y-5">
        {/* Top Action Bar */}
        <Card className="bg-white shadow-sm border-border">
          <CardContent className="p-4">
            <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-4">
              <div className="min-w-0">
                <div className="flex items-center gap-2 mb-1">
                  <span className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full bg-emerald-50 border border-emerald-200 text-emerald-700 text-xs font-medium">
                    <CheckCircle2 className="h-3.5 w-3.5" />
                    CV Công khai
                  </span>
                  <span className="text-xs text-muted">Rikkei Jobs</span>
                </div>
                <h1 className="text-xl font-bold text-foreground truncate">{cv.title}</h1>
                {cv.targetPosition && (
                  <p className="text-sm text-primary font-medium truncate">{cv.targetPosition}</p>
                )}
              </div>

              <div className="flex flex-wrap items-center gap-2 shrink-0">
                <div className="inline-flex rounded-lg bg-slate-100 p-1">
                  <button
                    type="button"
                    onClick={() => setViewMode("pdf")}
                    className={`px-3 py-1.5 rounded-md text-xs font-medium transition-colors flex items-center gap-1.5 ${
                      viewMode === "pdf"
                        ? "bg-white text-primary shadow-2xs"
                        : "text-muted hover:text-foreground"
                    }`}
                  >
                    <FileText className="h-3.5 w-3.5" />
                    Xem dạng PDF
                  </button>
                  <button
                    type="button"
                    onClick={() => setViewMode("web")}
                    className={`px-3 py-1.5 rounded-md text-xs font-medium transition-colors flex items-center gap-1.5 ${
                      viewMode === "web"
                        ? "bg-white text-primary shadow-2xs"
                        : "text-muted hover:text-foreground"
                    }`}
                  >
                    <Eye className="h-3.5 w-3.5" />
                    Xem bản TopCV
                  </button>
                </div>

                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  leftIcon={<ExternalLink className="h-4 w-4" />}
                  onClick={() => window.open(directInlinePdfUrl, "_blank", "noopener,noreferrer")}
                >
                  Mở PDF
                </Button>

                <Button
                  type="button"
                  variant="primary"
                  size="sm"
                  leftIcon={<Download className="h-4 w-4" />}
                  onClick={handleDownloadPdf}
                  isLoading={downloading}
                >
                  Tải file PDF
                </Button>

                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  leftIcon={copied ? <Check className="h-4 w-4 text-emerald-600" /> : <Copy className="h-4 w-4" />}
                  onClick={handleCopyLink}
                >
                  {copied ? "Đã chép" : "Sao chép link"}
                </Button>
              </div>
            </div>
          </CardContent>
        </Card>

        {/* Main Content: PDF Viewer Mode vs Web TopCV Mode */}
        {viewMode === "pdf" ? (
          <div className="space-y-4">
            {pdfLoading ? (
              <Card className="bg-white">
                <CardContent className="py-24 text-center">
                  <Loader2 className="h-10 w-10 animate-spin text-primary mx-auto mb-3" />
                  <p className="text-sm font-medium text-foreground">Đang chuẩn bị CV dưới dạng PDF...</p>
                  <p className="text-xs text-muted mt-1">Vui lòng đợi trong giây lát</p>
                </CardContent>
              </Card>
            ) : pdfError || !pdfBlobUrl ? (
              <Card className="bg-white">
                <CardContent className="py-16 text-center space-y-4">
                  <AlertCircle className="h-10 w-10 text-amber-500 mx-auto" />
                  <div>
                    <p className="text-sm font-medium text-foreground">Không thể tải trực tiếp khung PDF</p>
                    <p className="text-xs text-muted mt-1">
                      Bạn có thể thử tải lại hoặc chuyển sang bản Web TopCV để xem ngay.
                    </p>
                  </div>
                  <div className="flex items-center justify-center gap-2">
                    <Button type="button" variant="outline" size="sm" onClick={() => refetchPdf()}>
                      Thử lại
                    </Button>
                    <Button type="button" variant="primary" size="sm" onClick={() => setViewMode("web")}>
                      Xem bản TopCV
                    </Button>
                  </div>
                </CardContent>
              </Card>
            ) : (
              <>
                {/* Desktop inline PDF viewer */}
                <div className="hidden md:block">
                  <iframe
                    src={`${pdfBlobUrl}#view=FitH`}
                    title={cv.title}
                    className="w-full h-[85vh] min-h-[780px] rounded-xl border border-slate-300 bg-white shadow-lg"
                  />
                </div>

                {/* Mobile-friendly PDF action + TopCV fallback so phone QR scans never show a blank iframe */}
                <div className="md:hidden space-y-4">
                  <Card className="bg-primary/5 border-primary/20">
                    <CardContent className="p-4 flex flex-col gap-3 text-center">
                      <p className="text-sm font-medium text-foreground">
                        Xem hoặc tải file PDF trực tiếp trên thiết bị di động
                      </p>
                      <div className="flex items-center justify-center gap-2">
                        <Button
                          type="button"
                          variant="outline"
                          size="sm"
                          leftIcon={<ExternalLink className="h-4 w-4" />}
                          onClick={() => window.open(directInlinePdfUrl, "_blank", "noopener,noreferrer")}
                        >
                          Mở PDF toàn màn hình
                        </Button>
                        <Button
                          type="button"
                          variant="primary"
                          size="sm"
                          leftIcon={<Download className="h-4 w-4" />}
                          onClick={handleDownloadPdf}
                          isLoading={downloading}
                        >
                          Tải PDF
                        </Button>
                      </div>
                    </CardContent>
                  </Card>

                  {previewData?.data && (
                    <div className="overflow-x-auto pb-4">
                      <TopCVTemplate
                        title={previewData.data.title || cv.title}
                        targetPosition={previewData.data.targetPosition || cv.targetPosition}
                        header={previewData.data.header}
                        sections={previewData.data.sections || []}
                        publicToken={cv.publicToken}
                        isPublic={true}
                        publicBaseUrl={window.location.origin}
                      />
                    </div>
                  )}
                </div>
              </>
            )}
          </div>
        ) : (
          <div className="overflow-x-auto flex justify-center py-2">
            {previewData?.data ? (
              <TopCVTemplate
                title={previewData.data.title || cv.title}
                targetPosition={previewData.data.targetPosition || cv.targetPosition}
                header={previewData.data.header}
                sections={previewData.data.sections || []}
                publicToken={cv.publicToken}
                isPublic={true}
                publicBaseUrl={window.location.origin}
              />
            ) : (
              <Card className="w-full bg-white">
                <CardContent className="py-16 text-center text-muted text-sm">
                  Đang tải dữ liệu CV...
                </CardContent>
              </Card>
            )}
          </div>
        )}

        {publicInternships.length > 0 && (
          <InternshipBlock
            itemsOverride={publicInternships}
            internName={previewData?.data?.header?.fullName || cv.title}
            readOnly
          />
        )}

        <div className="text-center text-xs text-muted pb-6">
          CV được tạo từ <strong>Rikkei Jobs</strong> • Mã định danh: {cv.publicToken}
        </div>
      </div>
    </div>
  );
}
