import React, { useState } from "react";
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import {
  Mail,
  Edit,
  Eye,
  RotateCcw,
  Loader2,
  Save,
  AlertCircle,
  CheckCircle,
  Code,
  FileText,
} from "lucide-react";
import { toast } from "sonner";
import { confirmAction } from "../../store/useConfirmStore";
import {
  adminEmailTemplatesApi,
  type EmailTemplate,
  type UpdateEmailTemplateRequest,
  type PreviewEmailTemplateRequest,
  type PreviewEmailTemplateResponse,
} from "../../api/endpoints/admin-email-templates.api";
import {
  Card,
  CardHeader,
  CardTitle,
  CardDescription,
  CardContent,
} from "../../components/common/Card";
import { Button } from "../../components/common/Button";
import { Badge } from "../../components/common/Badge";
import { Input } from "../../components/ui/input";
import { Textarea } from "../../components/ui/textarea";
import { Dialog, DialogContent, DialogHeader, DialogTitle, DialogFooter } from "../../components/ui/dialog";
import { Tabs, TabsList, TabsTrigger, TabsContent } from "../../components/ui/tabs";
import { format } from "date-fns";
import { vi } from "date-fns/locale";
import { cn } from "../../utils/cn";
import { shouldToastInCatch } from "@/utils/jobSafety";

const TEMPLATE_LABELS: Record<string, string> = {
  INTERVIEW_INVITATION: "Mời phỏng vấn",
  SCHEDULE_REMINDER: "Nhắc lịch phỏng vấn",
  OFFER_SENT: "Gửi Offer",
  PASSWORD_RESET: "Đặt lại mật khẩu",
};

const TEMPLATE_ICONS: Record<string, React.ReactNode> = {
  INTERVIEW_INVITATION: <Mail className="h-4 w-4" />,
  SCHEDULE_REMINDER: <Mail className="h-4 w-4" />,
  OFFER_SENT: <Mail className="h-4 w-4" />,
  PASSWORD_RESET: <Mail className="h-4 w-4" />,
};

const SAMPLE_PREVIEW_VALUES: Record<string, string> = {
  candidateName: "Nguyễn Văn A",
  userName: "Nguyễn Văn A",
  jobTitle: "Java Backend Developer",
  companyName: "Rikkeisoft",
  interviewTime: "09:30 ngày 25/12/2026",
  interviewLocation: "https://meet.rikkeijobs.vn/room/demo",
  salary: "18.000.000 VNĐ",
  startDate: "02/01/2027",
  responseDeadline: "28/12/2026",
  resetLink: "https://rikkeijobs.vn/reset-password?token=demo-token",
  expiryHours: "24",
  appName: "Rikkei Jobs",
};

function buildDefaultPreviewVariables(variables: string[]): Record<string, string> {
  return variables.reduce<Record<string, string>>((acc, variable) => {
    if (SAMPLE_PREVIEW_VALUES[variable]) {
      acc[variable] = SAMPLE_PREVIEW_VALUES[variable];
    } else if (/link|url/i.test(variable)) {
      acc[variable] = `https://rikkeijobs.vn/preview/${encodeURIComponent(variable)}`;
    } else {
      acc[variable] = `Mẫu ${variable}`;
    }
    return acc;
  }, {});
}

function formatDate(iso?: string | null): string {
  if (!iso) return "—";
  try {
    return format(new Date(iso), "dd/MM/yyyy HH:mm", { locale: vi });
  } catch {
    return iso;
  }
}

/**
 * Cô lập HTML email preview trong iframe sandbox="" để chặn thực thi JS/XSS và truy cập DOM/storage.
 */
function SafeEmailPreviewFrame({ html, className }: { html: string; className?: string }) {
  const safeDoc = `<!DOCTYPE html><html><head><meta charset="utf-8"><style>body{margin:0;padding:12px;font-family:system-ui,-apple-system,sans-serif;font-size:14px;line-height:1.5;color:#0f172a;word-break:break-word;}</style></head><body>${html || ""}</body></html>`;
  return (
    <iframe
      title="Xem trước nội dung email"
      sandbox=""
      srcDoc={safeDoc}
      className={cn("w-full border-0 bg-white rounded", className)}
    />
  );
}

function StatusBadge({ isCustomized }: { isCustomized: boolean }) {
  return (
    <Badge variant={isCustomized ? "default" : "outline"} className="gap-1">
      {isCustomized ? (
        <>
          <Edit className="h-3 w-3" />
          Đã tùy chỉnh
        </>
      ) : (
        <>
          <CheckCircle className="h-3 w-3" />
          Mặc định
        </>
      )}
    </Badge>
  );
}

export const AdminEmailTemplatesPage: React.FC = () => {
  const queryClient = useQueryClient();
  const [activeTab, setActiveTab] = useState<string>("editor");
  const [selectedTemplate, setSelectedTemplate] = useState<EmailTemplate | null>(null);
  const [editForm, setEditForm] = useState<UpdateEmailTemplateRequest>({ subject: "", body: "" });
  const [previewDialogOpen, setPreviewDialogOpen] = useState(false);
  const [previewData, setPreviewData] = useState<PreviewEmailTemplateResponse | null>(null);
  const [previewVariables, setPreviewVariables] = useState<Record<string, string>>({});

  // Fetch all templates
  const { data: templates, isLoading, isError, refetch } = useQuery<EmailTemplate[]>({
    queryKey: ["admin-email-templates"],
    queryFn: adminEmailTemplatesApi.getAllTemplates,
    staleTime: 30 * 1000,
  });

  // Update template mutation
  const updateMutation = useMutation({
    mutationFn: ({ code, request }: { code: string; request: UpdateEmailTemplateRequest }) =>
      adminEmailTemplatesApi.updateTemplate(code, request),
    onSuccess: (updated) => {
      toast.success("Cập nhật template thành công");
      queryClient.invalidateQueries({ queryKey: ["admin-email-templates"] });
      setSelectedTemplate(updated);
      setEditForm({ subject: updated.subject, body: updated.body });
      setPreviewData(null);
    },
    onError: (error: any) => {
      if (shouldToastInCatch(error)) {
        toast.error(error?.response?.data?.message || "Không thể cập nhật template");
      }
    },
  });

  // Reset template mutation
  const resetMutation = useMutation({
    mutationFn: (code: string) => adminEmailTemplatesApi.resetTemplate(code),
    onSuccess: (reset) => {
      toast.success("Đã khôi phục template mặc định");
      queryClient.invalidateQueries({ queryKey: ["admin-email-templates"] });
      setSelectedTemplate(reset);
      setEditForm({ subject: reset.subject, body: reset.body });
      setPreviewData(null);
    },
    onError: (error: any) => {
      if (shouldToastInCatch(error)) {
        toast.error(error?.response?.data?.message || "Không thể khôi phục template");
      }
    },
  });

  // Preview template mutation
  const previewMutation = useMutation({
    mutationFn: ({ code, request }: { code: string; request: PreviewEmailTemplateRequest }) =>
      adminEmailTemplatesApi.previewTemplate(code, request),
    onSuccess: (data) => {
      setPreviewData(data);
      setPreviewDialogOpen(true);
    },
    onError: (error: any) => {
      if (shouldToastInCatch(error)) {
        toast.error(error?.response?.data?.message || "Không thể xem trước template");
      }
    },
  });

  const handleSelectTemplate = (template: EmailTemplate) => {
    setSelectedTemplate(template);
    setEditForm({ subject: template.subject, body: template.body });
    setPreviewVariables(buildDefaultPreviewVariables(template.variables));
    setPreviewData(null);
    setActiveTab("editor");
  };

  const handleSave = () => {
    if (!selectedTemplate) return;
    if (!editForm.subject.trim() || !editForm.body.trim()) {
      toast.error("Vui lòng điền đầy đủ subject và body");
      return;
    }
    updateMutation.mutate({ code: selectedTemplate.code, request: editForm });
  };

  const handleReset = async () => {
    if (!selectedTemplate) return;
    const ok = await confirmAction({
      title: "Khôi phục mẫu email mặc định",
      message: `Bạn có chắc muốn khôi phục mẫu "${TEMPLATE_LABELS[selectedTemplate.code] || selectedTemplate.code}" về mặc định?`,
      confirmLabel: "Khôi phục",
      variant: "danger",
    });
    if (ok) {
      resetMutation.mutate(selectedTemplate.code);
    }
  };

  const handlePreview = () => {
    if (!selectedTemplate) return;
    previewMutation.mutate({
      code: selectedTemplate.code,
      request: { variables: previewVariables },
    });
  };

  const handleVariableChange = (variable: string, value: string) => {
    setPreviewVariables({ ...previewVariables, [variable]: value });
  };

  if (isLoading) {
    return (
      <div className="space-y-4">
        {[...Array(5)].map((_, i) => (
          <div key={i} className="animate-pulse h-16 border rounded-lg" />
        ))}
      </div>
    );
  }

  if (isError) {
    return (
      <div className="text-center py-8 text-rose-600">
        <AlertCircle className="h-8 w-8 mx-auto mb-2" />
        <p>Không thể tải danh sách template</p>
        <Button variant="outline" size="sm" className="mt-2" onClick={() => refetch()}>
          Thử lại
        </Button>
      </div>
    );
  }

  return (
    <div className="w-full space-y-6">
      {/* Header */}
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between border-b border-border pb-4">
        <div>
          <h1 className="text-2xl font-bold text-foreground flex items-center gap-2.5">
            <Mail className="h-6 w-6 text-primary" />
            Template Email Hệ Thống
          </h1>
          <p className="mt-1 text-sm text-muted">
            Quản lý nội dung email hệ thống: mời phỏng vấn, nhắc lịch, gửi Offer, reset mật khẩu
          </p>
        </div>
        <div className="flex items-center gap-2">
          <Button variant="outline" size="sm" leftIcon={<Loader2 className={`h-4 w-4 ${isLoading ? "animate-spin" : ""}`} />} onClick={() => refetch()} disabled={isLoading}>
            Làm mới
          </Button>
        </div>
      </div>

      {/* Main Content - Split View */}
      <div className="grid lg:grid-cols-3 gap-6">
        {/* Left Panel - List */}
        <Card className="lg:col-span-1 flex flex-col">
          <CardHeader>
            <CardTitle className="flex items-center gap-2">
              <FileText className="h-5 w-5" />
              Danh sách Template
            </CardTitle>
            <CardDescription>Chọn một template để chỉnh sửa</CardDescription>
          </CardHeader>
          <CardContent className="flex-1 overflow-y-auto">
            {templates?.map((template) => (
              <button
                key={template.code}
                onClick={() => handleSelectTemplate(template)}
                className={cn(
                  "w-full text-left p-3 rounded-lg border transition-colors flex flex-col gap-1",
                  selectedTemplate?.code === template.code
                    ? "border-primary bg-primary/5"
                    : "border-border hover:bg-slate-50"
                )}
              >
                <div className="flex items-center gap-2">
                  {TEMPLATE_ICONS[template.code] || <Mail className="h-4 w-4" />}
                  <span className="font-medium">{TEMPLATE_LABELS[template.code] || template.code}</span>
                </div>
                <div className="flex items-center gap-2 text-xs">
                  <StatusBadge isCustomized={template.isCustomized} />
                </div>
                {template.updatedAt && (
                  <p className="text-xs text-muted">
                    Cập nhật: {formatDate(template.updatedAt)}
                  </p>
                )}
              </button>
            ))}
          </CardContent>
        </Card>

        {/* Right Panel - Editor/Preview */}
        <Card className="lg:col-span-2 flex flex-col">
          <CardHeader>
            <CardTitle className="flex items-center gap-2">
              {selectedTemplate ? TEMPLATE_ICONS[selectedTemplate.code] : <Mail className="h-5 w-5" />}
              {selectedTemplate ? TEMPLATE_LABELS[selectedTemplate.code] || selectedTemplate.code : "Chọn template"}
            </CardTitle>
            <CardDescription>
              {selectedTemplate
                ? selectedTemplate.isCustomized
                  ? "Template đã được tùy chỉnh. Bạn có thể khôi phục về mặc định."
                  : "Template đang sử dụng nội dung mặc định."
                : "Chọn một template từ danh sách bên trái để bắt đầu chỉnh sửa."}
            </CardDescription>
          </CardHeader>
          <CardContent className="flex-1">
            {selectedTemplate ? (
              <Tabs value={activeTab} onValueChange={setActiveTab} className="w-full h-full">
                <TabsList className="grid w-full grid-cols-2">
                  <TabsTrigger value="editor">
                    <Edit className="h-4 w-4 mr-2" />
                    Chỉnh sửa
                  </TabsTrigger>
                  <TabsTrigger value="preview">
                    <Eye className="h-4 w-4 mr-2" />
                    Xem trước
                  </TabsTrigger>
                </TabsList>

                {/* Editor Tab */}
                <TabsContent value="editor" className="mt-4 flex-1 overflow-y-auto">
                  <div className="space-y-4">
                    <div>
                      <label htmlFor="subject" className="block text-sm font-medium mb-1">
                        Subject <span className="text-rose-500">*</span>
                      </label>
                      <Input
                        id="subject"
                        value={editForm.subject}
                        onChange={(e) => setEditForm({ ...editForm, subject: e.target.value })}
                        placeholder="Nhập subject..."
                        maxLength={255}
                        className="w-full"
                      />
                      <p className="text-xs text-muted mt-1">
                        Tối đa 255 ký tự ({editForm.subject.length}/255)
                        {editForm.subject.includes("{{") && " - Có biến động"}
                      </p>
                    </div>

                    <div>
                      <label htmlFor="body" className="block text-sm font-medium mb-1">
                        Body (HTML) <span className="text-rose-500">*</span>
                      </label>
                      <Textarea
                        id="body"
                        value={editForm.body}
                        onChange={(e) => setEditForm({ ...editForm, body: e.target.value })}
                        placeholder="Nhập nội dung HTML..."
                        rows={12}
                        className="w-full font-mono text-sm"
                      />
                    </div>

                    {/* Valid Variables */}
                    <div className="border-t pt-4">
                      <h4 className="text-sm font-medium mb-2 flex items-center gap-1">
                        <Code className="h-4 w-4" />
                        Biến hợp lệ cho template này:
                      </h4>
                      <div className="flex flex-wrap gap-2">
                        {selectedTemplate.variables.map((v) => (
                          <Badge key={v} variant="outline" className="cursor-pointer" onClick={() => {
                            const textarea = document.getElementById("body") as HTMLTextAreaElement;
                            if (textarea) {
                              const cursorPos = textarea.selectionStart;
                              const textBefore = editForm.body.substring(0, cursorPos);
                              const textAfter = editForm.body.substring(cursorPos);
                              setEditForm({ ...editForm, body: textBefore + `{{${v}}}` + textAfter });
                            }
                          }}>
                            {"{{" + v + "}}"}
                          </Badge>
                        ))}
                      </div>
                      <p className="text-xs text-muted mt-1">Click vào biến để chèn vào vị trí con trỏ trong Body</p>
                    </div>

                    <div className="flex gap-3 pt-4 border-t">
                      <Button
                        onClick={handleSave}
                        disabled={updateMutation.isPending}
                        className="flex-1"
                      >
                        {updateMutation.isPending ? (
                          <>
                            <Loader2 className="h-4 w-4 animate-spin mr-2" />
                            Đang lưu...
                          </>
                        ) : (
                          <>
                            <Save className="h-4 w-4 mr-2" />
                            Lưu thay đổi
                          </>
                        )}
                      </Button>
                      <Button
                        variant="outline"
                        onClick={handleReset}
                        disabled={resetMutation.isPending || !selectedTemplate.isCustomized}
                      >
                        {resetMutation.isPending ? (
                          <>
                            <Loader2 className="h-4 w-4 animate-spin mr-2" />
                            Đang khôi phục...
                          </>
                        ) : (
                          <>
                            <RotateCcw className="h-4 w-4 mr-2" />
                            Khôi phục mặc định
                          </>
                        )}
                      </Button>
                    </div>
                  </div>
                </TabsContent>

                {/* Preview Tab */}
                <TabsContent value="preview" className="mt-4 flex-1 overflow-y-auto">
                  {previewData && previewData.error ? (
                    <div className="p-4 bg-rose-50 border border-rose-200 rounded-lg text-rose-700">
                      <p className="font-medium mb-2 flex items-center gap-2">
                        <AlertCircle className="h-4 w-4" />
                        Lỗi validate/sanitize:
                      </p>
                      <p className="text-sm">{previewData.error}</p>
                    </div>
                  ) : previewData ? (
                    <div className="space-y-4">
                      <div>
                        <label className="block text-sm font-medium mb-1">Subject (rendered)</label>
                        <div className="p-3 bg-surface text-foreground rounded-lg border border-border font-medium">{previewData.subject}</div>
                      </div>
                      <div>
                        <label className="block text-sm font-medium mb-1">Body (rendered)</label>
                        <div className="p-2 bg-surface rounded-lg border border-border min-h-[240px]">
                          <SafeEmailPreviewFrame html={previewData.body} className="min-h-[240px]" />
                        </div>
                      </div>
                    </div>
                  ) : (
                    <div className="text-center py-12 text-muted">
                      <Eye className="h-12 w-12 mx-auto mb-4 opacity-50" />
                      <p>Nhấn "Xem trước" để hiển thị preview</p>
                    </div>
                  )}

                  {/* Preview Variables Input */}
                  <div className="border-t pt-4 mt-4">
                    <h4 className="text-sm font-medium mb-3">Giá trị biến cho preview:</h4>
                    <div className="grid gap-3 sm:grid-cols-2">
                      {selectedTemplate.variables.map((v: string) => (
                        <div key={v}>
                          <label className="block text-xs text-muted mb-1">{"{{" + v + "}}"}</label>
                          <Input
                            value={previewVariables[v] ?? ""}
                            onChange={(e) => handleVariableChange(v, e.target.value)}
                            placeholder={`Giá trị cho ${v}`}
                            className="text-sm"
                          />
                        </div>
                      ))}
                    </div>
                    <Button
                      variant="outline"
                      leftIcon={
                        previewMutation.isPending ? (
                          <Loader2 className="h-4 w-4 animate-spin" />
                        ) : (
                          <Eye className="h-4 w-4" />
                        )
                      }
                      onClick={handlePreview}
                      disabled={previewMutation.isPending}
                      className="mt-4"
                    >
                      {previewMutation.isPending ? "Đang render..." : "Xem trước"}
                    </Button>
                  </div>
                </TabsContent>
              </Tabs>
            ) : (
              <div className="flex-1 flex items-center justify-center text-muted">
                <FileText className="h-16 w-16 mx-auto mb-4 opacity-50" />
                <p>Chọn một template từ danh sách bên trái để bắt đầu chỉnh sửa</p>
              </div>
            )}
          </CardContent>
        </Card>
      </div>

      {/* Preview Dialog */}
      <Dialog open={previewDialogOpen} onOpenChange={setPreviewDialogOpen}>
        <DialogContent className="max-w-3xl max-h-[80vh]">
          <DialogHeader>
            <DialogTitle>Xem trước Email</DialogTitle>
          </DialogHeader>
          <div className="space-y-4 py-2 max-h-[60vh] overflow-y-auto">
            {previewData && previewData.error ? (
              <div className="p-4 bg-rose-50 border border-rose-200 rounded-lg text-rose-700">
                <p className="font-medium mb-2 flex items-center gap-2">
                  <AlertCircle className="h-4 w-4" />
                  Lỗi validate/sanitize:
                </p>
                <p className="text-sm">{previewData.error}</p>
              </div>
            ) : previewData ? (
              <div className="space-y-4">
                <div>
                  <label className="block text-sm font-medium mb-1">Subject</label>
                  <div className="p-3 bg-surface text-foreground rounded-lg border border-border font-medium">{previewData.subject}</div>
                </div>
                <div>
                  <label className="block text-sm font-medium mb-1">Body</label>
                  <div className="p-2 bg-surface rounded-lg border border-border min-h-[320px]">
                    <SafeEmailPreviewFrame html={previewData.body} className="min-h-[340px]" />
                  </div>
                </div>
              </div>
            ) : (
              <div className="flex items-center justify-center py-8">
                <Loader2 className="h-8 w-8 animate-spin text-primary" />
              </div>
            )}
          </div>
          <DialogFooter>
            <Button onClick={() => setPreviewDialogOpen(false)}>Đóng</Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </div>
  );
};

export default AdminEmailTemplatesPage;