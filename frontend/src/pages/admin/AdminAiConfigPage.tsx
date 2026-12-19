import React, { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import {
  Cpu,
  Power,
  Save,
  RefreshCw,
  ShieldAlert,
  SlidersHorizontal,
  Clock,
  Database,
} from "lucide-react";
import {
  adminAiApi,
  type AiConfigDto,
  type AiProviderType,
  type UpdateAiConfigPayload,
} from "../../api/endpoints/adminAi.api";
import { Card, CardContent, CardHeader, CardTitle } from "../../components/common/Card";
import { Button } from "../../components/common/Button";
import { Badge } from "../../components/common/Badge";

const PROVIDER_MODELS: Record<AiProviderType, string[]> = {
  mock: ["mock-default"],
  openai: ["gpt-4o-mini", "gpt-4o", "gpt-4.1-mini"],
  gemini: [
    "gemini-3.8-flash",
    "gemini-3.1-flash-lite",
    "gemini-3.6-flash",
    "gemini-3.5-flash",
    "gemini-3.5-flash-lite",
    "gemini-2.5-flash-lite",
  ],
  claude: ["claude-3-5-haiku-latest", "claude-3-5-sonnet-latest"],
};

const INTERVIEW_TIME_PRESETS = [
  { sec: 180, label: "3 phút" },
  { sec: 240, label: "4 phút" },
  { sec: 300, label: "5 phút" },
  { sec: 420, label: "7 phút" },
  { sec: 600, label: "10 phút" },
];

export const AdminAiConfigPage: React.FC = () => {
  const { data, dataUpdatedAt, isLoading, isError, refetch, isFetching } = useQuery({
    queryKey: ["admin-ai-config"],
    queryFn: () => adminAiApi.getConfig(),
  });

  if (isLoading) {
    return (
      <div className="max-w-6xl mx-auto space-y-5 animate-pulse">
        <div className="h-16 bg-surface rounded-xl border border-border" />
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-5">
          <div className="lg:col-span-7 space-y-5">
            <div className="h-64 bg-surface rounded-xl border border-border" />
            <div className="h-72 bg-surface rounded-xl border border-border" />
          </div>
          <div className="lg:col-span-5 space-y-5">
            <div className="h-56 bg-surface rounded-xl border border-border" />
            <div className="h-44 bg-surface rounded-xl border border-border" />
          </div>
        </div>
      </div>
    );
  }

  if (isError) {
    return (
      <Card className="border-rose-200 bg-rose-50/50 max-w-xl mx-auto">
        <CardContent className="p-6 space-y-3">
          <div className="text-base font-semibold text-rose-800">Không thể tải cấu hình AI</div>
          <p className="text-sm text-rose-700">Đã xảy ra lỗi khi kết nối tới ai-career-service.</p>
          <Button
            type="button"
            variant="outline"
            size="sm"
            onClick={() => void refetch()}
            isLoading={isFetching}
            leftIcon={<RefreshCw className="h-4 w-4" />}
          >
            Thử lại
          </Button>
        </CardContent>
      </Card>
    );
  }

  return (
    <AdminAiConfigForm
      key={dataUpdatedAt}
      config={data?.data}
      refetch={refetch}
      isFetching={isFetching}
    />
  );
};

interface AdminAiConfigFormProps {
  config: AiConfigDto | undefined;
  refetch: () => Promise<unknown>;
  isFetching: boolean;
}

const INPUT_CLASS =
  "w-full rounded-lg border border-border bg-background px-3 py-2 text-sm text-foreground focus:outline-none focus:ring-2 focus:ring-primary/30 focus:border-primary transition-colors";

const AdminAiConfigForm: React.FC<AdminAiConfigFormProps> = ({ config, refetch, isFetching }) => {
  const queryClient = useQueryClient();
  const rawProvider = (config?.provider || "mock").toLowerCase() as AiProviderType;
  const initialProvider: AiProviderType = PROVIDER_MODELS[rawProvider] ? rawProvider : "mock";

  const [provider, setProvider] = useState<AiProviderType>(initialProvider);
  const [model, setModel] = useState<string>(config?.model || "mock-default");
  const [temperature, setTemperature] = useState<number>(config?.temperature ?? 0.7);
  const [maxTokens, setMaxTokens] = useState<number>(config?.maxTokens ?? 1024);
  const [dailyLimitPerUser, setDailyLimitPerUser] = useState<number>(config?.dailyLimitPerUser ?? 30);
  const [practiceQuestionSeconds, setPracticeQuestionSeconds] = useState<number>(
    config?.practiceQuestionSeconds ?? 300
  );
  const [practiceDailyLimit, setPracticeDailyLimit] = useState<number>(
    config?.practiceDailyLimit ?? 5
  );
  const [draftDailyLimit, setDraftDailyLimit] = useState<number>(
    config?.draftDailyLimit ?? 30
  );
  const [draftMaxPerCv, setDraftMaxPerCv] = useState<number>(
    config?.draftMaxPerCv ?? 5
  );
  const [logRetentionDays, setLogRetentionDays] = useState<number>(
    config?.logRetentionDays ?? 90
  );
  const [enabled, setEnabled] = useState<boolean>(config ? Boolean(config.enabled) : true);

  const updateMutation = useMutation({
    mutationFn: (payload: UpdateAiConfigPayload) => adminAiApi.updateConfig(payload),
    onSuccess: (res) => {
      toast.success(res.message || "Cập nhật cấu hình AI thành công!");
      queryClient.invalidateQueries({ queryKey: ["admin-ai-config"] });
    },
    onError: (err: any) => {
      toast.error(err?.response?.data?.message || "Không thể cập nhật cấu hình AI.");
    },
  });

  const handleProviderChange = (nextProvider: AiProviderType) => {
    setProvider(nextProvider);
    const presets = PROVIDER_MODELS[nextProvider];
    if (presets && presets.length > 0) {
      setModel(presets[0]);
    }
  };

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    updateMutation.mutate({
      provider,
      model: model.trim(),
      temperature: Number(temperature),
      maxTokens: Number(maxTokens),
      dailyLimitPerUser: Number(dailyLimitPerUser),
      enabled,
      practiceQuestionSeconds: Number(practiceQuestionSeconds),
      practiceDailyLimit: Number(practiceDailyLimit),
      draftDailyLimit: Number(draftDailyLimit),
      draftMaxPerCv: Number(draftMaxPerCv),
      logRetentionDays: Number(logRetentionDays),
    });
  };

  return (
    <form onSubmit={handleSubmit} className="max-w-6xl mx-auto space-y-5 pb-12">
      {/* Header + Actions */}
      <div className="pb-4 border-b border-border flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div className="flex items-center gap-3 min-w-0">
          <span className="p-2.5 rounded-xl bg-primary-light text-primary shrink-0">
            <Cpu className="h-6 w-6" />
          </span>
          <div className="min-w-0">
            <div className="flex flex-wrap items-center gap-2.5">
              <h1 className="text-2xl font-bold text-foreground">Cấu hình AI</h1>
              <Badge variant={enabled ? "verified" : "danger"}>
                {enabled ? "AI đang BẬT" : "AI đang TẠM TẮT"}
              </Badge>
            </div>
            <p className="text-xs text-muted mt-0.5">
              Quản lý mô hình LLM, hạn mức sử dụng, thời gian phỏng vấn và lưu trữ nhật ký AI không cần restart
            </p>
          </div>
        </div>

        <div className="flex items-center gap-2.5 shrink-0">
          <Button
            type="button"
            variant="outline"
            size="sm"
            onClick={() => void refetch()}
            isLoading={isFetching}
            leftIcon={<RefreshCw className="h-4 w-4" />}
          >
            Tải lại
          </Button>
          <Button
            type="submit"
            variant="primary"
            size="sm"
            isLoading={updateMutation.isPending}
            leftIcon={<Save className="h-4 w-4" />}
          >
            Lưu cấu hình
          </Button>
        </div>
      </div>

      {!enabled && (
        <div className="rounded-xl border border-amber-300/60 bg-amber-50/90 px-4 py-3 text-sm text-amber-900 flex items-start gap-2.5">
          <ShieldAlert className="h-4 w-4 shrink-0 mt-0.5 text-amber-600" />
          <span>
            Chế độ AI đang tắt. Mọi tính năng AI (Gợi ý việc làm, Viết nháp CV, Luyện phỏng vấn, Trợ lý nghề nghiệp) sẽ trả thông báo{" "}
            <strong>&quot;AI đang tạm tắt&quot;</strong> và không gọi mô hình ngoài.
          </span>
        </div>
      )}

      {/* Bố cục 2 cột responsive */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-5 items-start">
        {/* Cột trái (7/12): Mô hình + Hạn mức nghiệp vụ */}
        <div className="lg:col-span-7 space-y-5">
          {/* Card 1: Mô hình & Hành vi AI */}
          <Card className="border-border">
            <CardHeader className="pb-3 border-b border-border/60">
              <CardTitle className="text-sm font-semibold flex items-center gap-2">
                <Cpu className="h-4 w-4 text-primary" />
                Mô hình &amp; Hành vi phản hồi
              </CardTitle>
            </CardHeader>
            <CardContent className="pt-5 space-y-5">
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                <div className="space-y-1.5">
                  <label className="block text-xs font-semibold uppercase tracking-wide text-muted">
                    Nhà cung cấp (Provider)
                  </label>
                  <select
                    value={provider}
                    onChange={(e) => handleProviderChange(e.target.value as AiProviderType)}
                    className={INPUT_CLASS}
                  >
                    <option value="mock">Mock (Nội bộ / Dev)</option>
                    <option value="openai">OpenAI</option>
                    <option value="gemini">Google Gemini</option>
                    <option value="claude">Anthropic Claude</option>
                  </select>
                </div>

                <div className="space-y-1.5">
                  <label className="block text-xs font-semibold uppercase tracking-wide text-muted">
                    Max Tokens đầu ra
                  </label>
                  <input
                    type="number"
                    min={64}
                    max={32768}
                    value={maxTokens}
                    onChange={(e) => setMaxTokens(Number(e.target.value))}
                    required
                    className={INPUT_CLASS}
                  />
                  <p className="text-[11px] text-muted">Khoảng hợp lệ: 64 – 32.768 token</p>
                </div>
              </div>

              <div className="space-y-1.5">
                <label className="block text-xs font-semibold uppercase tracking-wide text-muted">
                  Tên Model
                </label>
                <input
                  type="text"
                  value={model}
                  onChange={(e) => setModel(e.target.value)}
                  required
                  placeholder="Nhập tên model..."
                  className={INPUT_CLASS}
                />
                <div className="flex flex-wrap gap-1.5 pt-1">
                  {(PROVIDER_MODELS[provider] || []).map((preset) => (
                    <button
                      key={preset}
                      type="button"
                      onClick={() => setModel(preset)}
                      className={`text-[11px] px-2.5 py-1 rounded-md border transition-colors cursor-pointer ${
                        model === preset
                          ? "bg-primary-light text-primary border-primary/50 font-semibold"
                          : "bg-background text-muted border-border hover:text-foreground"
                      }`}
                    >
                      {preset}
                    </button>
                  ))}
                </div>
              </div>

              <div className="space-y-1.5 pt-1">
                <div className="flex items-center justify-between">
                  <label className="text-xs font-semibold uppercase tracking-wide text-muted">
                    Temperature (Độ sáng tạo)
                  </label>
                  <span className="font-mono text-xs font-bold px-2 py-0.5 rounded bg-primary-light text-primary">
                    {temperature.toFixed(1)}
                  </span>
                </div>
                <input
                  type="range"
                  min={0}
                  max={2}
                  step={0.1}
                  value={temperature}
                  onChange={(e) => setTemperature(parseFloat(e.target.value))}
                  className="w-full accent-primary cursor-pointer"
                />
                <div className="flex justify-between text-[11px] text-muted">
                  <span>0.0 (Chính xác)</span>
                  <span>1.0 (Cân bằng)</span>
                  <span>2.0 (Sáng tạo)</span>
                </div>
              </div>
            </CardContent>
          </Card>

          {/* Card 2: Hạn mức & Luyện phỏng vấn */}
          <Card className="border-border">
            <CardHeader className="pb-3 border-b border-border/60">
              <CardTitle className="text-sm font-semibold flex items-center gap-2">
                <SlidersHorizontal className="h-4 w-4 text-primary" />
                Luyện phỏng vấn &amp; Hạn mức sử dụng
              </CardTitle>
            </CardHeader>
            <CardContent className="pt-5 space-y-5">
              {/* Thời gian trả lời phỏng vấn (full width vì có preset) */}
              <div className="rounded-xl border border-border bg-background/60 p-4 space-y-2.5">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <label className="text-sm font-medium text-foreground">
                    Thời gian trả lời / câu hỏi phỏng vấn (giây)
                  </label>
                  <span className="font-mono text-xs font-semibold text-primary">
                    {Math.floor(practiceQuestionSeconds / 60)} phút{" "}
                    {practiceQuestionSeconds % 60 > 0 ? `${practiceQuestionSeconds % 60} giây` : ""}
                  </span>
                </div>
                <div className="flex flex-col sm:flex-row sm:items-center gap-2.5">
                  <input
                    type="number"
                    min={60}
                    max={900}
                    value={practiceQuestionSeconds}
                    onChange={(e) => setPracticeQuestionSeconds(Number(e.target.value))}
                    required
                    className={`${INPUT_CLASS} sm:w-36`}
                  />
                  <div className="flex flex-wrap gap-1.5">
                    {INTERVIEW_TIME_PRESETS.map((preset) => (
                      <button
                        key={preset.sec}
                        type="button"
                        onClick={() => setPracticeQuestionSeconds(preset.sec)}
                        className={`text-xs px-2.5 py-1.5 rounded-lg border transition-colors cursor-pointer ${
                          practiceQuestionSeconds === preset.sec
                            ? "bg-primary-light text-primary border-primary/50 font-semibold"
                            : "bg-surface text-muted border-border hover:text-foreground"
                        }`}
                      >
                        {preset.label}
                      </button>
                    ))}
                  </div>
                </div>
                <p className="text-[11px] text-muted">
                  Áp dụng ngay cho câu hỏi mới trong Luyện phỏng vấn &amp; Phỏng vấn với AI (60 – 900 giây).
                </p>
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                <div className="space-y-1.5">
                  <label className="block text-xs font-semibold uppercase tracking-wide text-muted">
                    Chat AI / người / ngày
                  </label>
                  <input
                    type="number"
                    min={1}
                    max={10000}
                    value={dailyLimitPerUser}
                    onChange={(e) => setDailyLimitPerUser(Number(e.target.value))}
                    required
                    className={INPUT_CLASS}
                  />
                  <p className="text-[11px] text-muted">Vượt ngưỡng trả HTTP 429 &amp; ghi log BLOCKED</p>
                </div>

                <div className="space-y-1.5">
                  <label className="block text-xs font-semibold uppercase tracking-wide text-muted">
                    Buổi luyện phỏng vấn / ngày
                  </label>
                  <input
                    type="number"
                    min={1}
                    max={50}
                    value={practiceDailyLimit}
                    onChange={(e) => setPracticeDailyLimit(Number(e.target.value))}
                    required
                    className={INPUT_CLASS}
                  />
                  <p className="text-[11px] text-muted">Giới hạn 1 – 50 phiên/ứng viên/ngày</p>
                </div>

                <div className="space-y-1.5">
                  <label className="block text-xs font-semibold uppercase tracking-wide text-muted">
                    Viết nháp CV / người / ngày
                  </label>
                  <input
                    type="number"
                    min={1}
                    max={200}
                    value={draftDailyLimit}
                    onChange={(e) => setDraftDailyLimit(Number(e.target.value))}
                    required
                    className={INPUT_CLASS}
                  />
                  <p className="text-[11px] text-muted">Giới hạn 1 – 200 lượt/ứng viên/ngày</p>
                </div>

                <div className="space-y-1.5">
                  <label className="block text-xs font-semibold uppercase tracking-wide text-muted">
                    Số bản nháp AI tối đa / CV
                  </label>
                  <input
                    type="number"
                    min={1}
                    max={20}
                    value={draftMaxPerCv}
                    onChange={(e) => setDraftMaxPerCv(Number(e.target.value))}
                    required
                    className={INPUT_CLASS}
                  />
                  <p className="text-[11px] text-muted">Tự động dọn bản cũ nhất khi vượt ngưỡng (1 – 20)</p>
                </div>
              </div>
            </CardContent>
          </Card>
        </div>

        {/* Cột phải (5/12): Vận hành, Lưu trữ log & Tóm tắt */}
        <div className="lg:col-span-5 space-y-5">
          {/* Card 3: Vận hành & Lưu trữ */}
          <Card className="border-border">
            <CardHeader className="pb-3 border-b border-border/60">
              <CardTitle className="text-sm font-semibold flex items-center gap-2">
                <Database className="h-4 w-4 text-primary" />
                Vận hành &amp; Lưu trữ nhật ký
              </CardTitle>
            </CardHeader>
            <CardContent className="pt-5 space-y-5">
              <div className="flex items-center justify-between gap-3 p-4 rounded-xl border border-border bg-background/60">
                <div className="flex items-start gap-3 min-w-0">
                  <Power
                    className={`h-5 w-5 shrink-0 mt-0.5 ${
                      enabled ? "text-emerald-500" : "text-rose-500"
                    }`}
                  />
                  <div className="min-w-0">
                    <div className="text-sm font-semibold text-foreground">
                      Trạng thái hoạt động AI
                    </div>
                    <div className="text-xs text-muted mt-0.5">
                      Tắt khẩn cấp để bảo trì hoặc kiểm soát chi phí token ngay lập tức
                    </div>
                  </div>
                </div>
                <button
                  type="button"
                  role="switch"
                  aria-checked={enabled}
                  onClick={() => setEnabled((prev) => !prev)}
                  className={`relative inline-flex h-6 w-11 shrink-0 items-center rounded-full transition-colors cursor-pointer ${
                    enabled ? "bg-emerald-600" : "bg-slate-400"
                  }`}
                >
                  <span
                    className={`inline-block h-4 w-4 transform rounded-full bg-white transition-transform ${
                      enabled ? "translate-x-6" : "translate-x-1"
                    }`}
                  />
                </button>
              </div>

              <div className="space-y-1.5">
                <label className="block text-xs font-semibold uppercase tracking-wide text-muted">
                  Thời gian lưu nhật ký AI (ngày)
                </label>
                <input
                  type="number"
                  min={7}
                  max={365}
                  value={logRetentionDays}
                  onChange={(e) => setLogRetentionDays(Number(e.target.value))}
                  required
                  className={INPUT_CLASS}
                />
                <p className="text-[11px] text-muted">
                  Tác vụ định kỳ lúc 03:00 (Asia/Ho_Chi_Minh) tự động xóa nhật ký cũ hơn số ngày này (7 – 365 ngày).
                </p>
              </div>
            </CardContent>
          </Card>

          {/* Card 4: Tóm tắt & Lịch sử cập nhật */}
          <Card className="border-border">
            <CardHeader className="pb-3 border-b border-border/60">
              <CardTitle className="text-sm font-semibold flex items-center gap-2">
                <Clock className="h-4 w-4 text-primary" />
                Tóm tắt cấu hình &amp; Cập nhật
              </CardTitle>
            </CardHeader>
            <CardContent className="pt-4 space-y-3 text-xs">
              <div className="grid grid-cols-2 gap-2.5">
                <div className="rounded-lg border border-border bg-background/60 p-2.5">
                  <div className="text-muted">Provider / Model</div>
                  <div className="font-semibold text-foreground truncate mt-0.5">
                    {provider} · {model || "—"}
                  </div>
                </div>
                <div className="rounded-lg border border-border bg-background/60 p-2.5">
                  <div className="text-muted">Phỏng vấn AI</div>
                  <div className="font-semibold text-foreground mt-0.5">
                    {practiceQuestionSeconds}s/câu · {practiceDailyLimit} buổi/ngày
                  </div>
                </div>
                <div className="rounded-lg border border-border bg-background/60 p-2.5">
                  <div className="text-muted">Chat / Nháp CV</div>
                  <div className="font-semibold text-foreground mt-0.5">
                    {dailyLimitPerUser} chat · {draftDailyLimit} nháp/ngày
                  </div>
                </div>
                <div className="rounded-lg border border-border bg-background/60 p-2.5">
                  <div className="text-muted">Lưu trữ</div>
                  <div className="font-semibold text-foreground mt-0.5">
                    {draftMaxPerCv} bản/CV · {logRetentionDays} ngày log
                  </div>
                </div>
              </div>

              <div className="pt-2 border-t border-border/60 space-y-1 text-muted">
                <div className="flex items-center justify-between gap-2">
                  <span>Cập nhật lần cuối:</span>
                  <span className="font-medium text-foreground">
                    {config?.updatedAt ? new Date(config.updatedAt).toLocaleString("vi-VN") : "—"}
                  </span>
                </div>
                <div className="flex items-center justify-between gap-2">
                  <span className="shrink-0">Người cập nhật:</span>
                  <span className="font-mono text-[11px] text-foreground truncate">
                    {config?.updatedBy || "Hệ thống (mặc định)"}
                  </span>
                </div>
              </div>
            </CardContent>
          </Card>
        </div>
      </div>
    </form>
  );
};

export default AdminAiConfigPage;
