import React, { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Cpu, Power, Save, RefreshCw, ShieldAlert } from "lucide-react";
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

export const AdminAiConfigPage: React.FC = () => {
  const { data, dataUpdatedAt, isLoading, isError, refetch, isFetching } = useQuery({
    queryKey: ["admin-ai-config"],
    queryFn: () => adminAiApi.getConfig(),
  });

  if (isLoading) {
    return (
      <div className="space-y-4 animate-pulse">
        <div className="h-16 bg-slate-200/70 rounded-xl" />
        <div className="h-72 bg-slate-200/70 rounded-xl" />
      </div>
    );
  }

  if (isError) {
    return (
      <Card className="border-rose-200 bg-rose-50/50 max-w-xl">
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
    <div className="space-y-6 pb-12 max-w-4xl">
      <div className="pb-4 border-b border-border flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
        <div className="flex items-center gap-3">
          <span className="p-2.5 rounded-xl bg-primary-light text-primary">
            <Cpu className="h-6 w-6" />
          </span>
          <div>
            <h1 className="text-2xl font-bold text-foreground">Cấu hình AI</h1>
            <p className="text-xs text-muted mt-0.5">
              Đổi provider, model, nhiệt độ, hạn mức lượt dùng/ngày và bật/tắt toàn bộ tính năng AI không cần restart
            </p>
          </div>
        </div>

        <Badge variant={enabled ? "verified" : "danger"}>
          {enabled ? "AI đang BẬT" : "AI đang TẠM TẮT"}
        </Badge>
      </div>

      {!enabled && (
        <div className="rounded-xl border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-800 flex items-start gap-2.5">
          <ShieldAlert className="h-4 w-4 shrink-0 mt-0.5 text-amber-600" />
          <span>
            Chế độ AI đang tắt. Mọi tính năng AI (Gợi ý việc làm, Viết nháp CV, Luyện phỏng vấn, Trợ lý nghề nghiệp) sẽ trả thông báo <strong>&quot;AI đang tạm tắt&quot;</strong> và không gọi mô hình ngoài.
          </span>
        </div>
      )}

      <form onSubmit={handleSubmit}>
        <Card className="border-border">
          <CardHeader>
            <CardTitle className="text-base">Tham số mô hình &amp; Hạn mức</CardTitle>
          </CardHeader>
          <CardContent className="space-y-6">
            {/* Bật / Tắt AI */}
            <div className="flex items-center justify-between p-4 rounded-xl border border-border bg-slate-50/70">
              <div className="flex items-center gap-3">
                <Power className={`h-5 w-5 ${enabled ? "text-emerald-600" : "text-rose-500"}`} />
                <div>
                  <div className="text-sm font-semibold text-foreground">Trạng thái hoạt động AI</div>
                  <div className="text-xs text-muted">
                    Tắt khẩn cấp để bảo trì hoặc kiểm soát chi phí ngay lập tức
                  </div>
                </div>
              </div>
              <button
                type="button"
                role="switch"
                aria-checked={enabled}
                onClick={() => setEnabled((prev) => !prev)}
                className={`relative inline-flex h-6 w-11 items-center rounded-full transition-colors ${
                  enabled ? "bg-emerald-600" : "bg-slate-300"
                }`}
              >
                <span
                  className={`inline-block h-4 w-4 transform rounded-full bg-white transition-transform ${
                    enabled ? "translate-x-6" : "translate-x-1"
                  }`}
                />
              </button>
            </div>

            <div className="grid grid-cols-1 md:grid-cols-2 gap-5">
              {/* Provider */}
              <div className="space-y-1.5">
                <label className="block text-sm font-medium text-foreground">Provider</label>
                <select
                  value={provider}
                  onChange={(e) => handleProviderChange(e.target.value as AiProviderType)}
                  className="w-full rounded-lg border border-border bg-white px-3 py-2 text-sm text-foreground focus:outline-none focus:ring-2 focus:ring-primary/30"
                >
                  <option value="mock">Mock (Nội bộ / Dev)</option>
                  <option value="openai">OpenAI</option>
                  <option value="gemini">Google Gemini</option>
                  <option value="claude">Anthropic Claude</option>
                </select>
              </div>

              {/* Model */}
              <div className="space-y-1.5">
                <label className="block text-sm font-medium text-foreground">Model</label>
                <input
                  type="text"
                  value={model}
                  onChange={(e) => setModel(e.target.value)}
                  required
                  placeholder="Nhập tên model..."
                  className="w-full rounded-lg border border-border bg-white px-3 py-2 text-sm text-foreground focus:outline-none focus:ring-2 focus:ring-primary/30"
                />
                <div className="flex flex-wrap gap-1.5 pt-1">
                  {(PROVIDER_MODELS[provider] || []).map((preset) => (
                    <button
                      key={preset}
                      type="button"
                      onClick={() => setModel(preset)}
                      className={`text-[11px] px-2 py-0.5 rounded-md border transition-colors ${
                        model === preset
                          ? "bg-primary-light text-primary border-primary/40 font-medium"
                          : "bg-slate-50 text-muted border-border hover:text-foreground"
                      }`}
                    >
                      {preset}
                    </button>
                  ))}
                </div>
              </div>

              {/* Temperature */}
              <div className="space-y-1.5">
                <div className="flex items-center justify-between">
                  <label className="text-sm font-medium text-foreground">Temperature (Độ sáng tạo)</label>
                  <span className="text-xs font-semibold text-primary">{temperature.toFixed(1)}</span>
                </div>
                <input
                  type="range"
                  min={0}
                  max={2}
                  step={0.1}
                  value={temperature}
                  onChange={(e) => setTemperature(parseFloat(e.target.value))}
                  className="w-full accent-primary"
                />
                <div className="flex justify-between text-[11px] text-muted">
                  <span>0.0 (Chính xác)</span>
                  <span>1.0 (Cân bằng)</span>
                  <span>2.0 (Sáng tạo)</span>
                </div>
              </div>

              {/* Max Tokens */}
              <div className="space-y-1.5">
                <label className="block text-sm font-medium text-foreground">Max Tokens</label>
                <input
                  type="number"
                  min={64}
                  max={32768}
                  value={maxTokens}
                  onChange={(e) => setMaxTokens(Number(e.target.value))}
                  required
                  className="w-full rounded-lg border border-border bg-white px-3 py-2 text-sm text-foreground focus:outline-none focus:ring-2 focus:ring-primary/30"
                />
                <p className="text-[11px] text-muted">Giới hạn token đầu ra tối đa mỗi lần gọi (64 – 32768)</p>
              </div>

              {/* Daily Limit */}
              <div className="space-y-1.5">
                <label className="block text-sm font-medium text-foreground">
                  Hạn mức Chat AI / người / ngày
                </label>
                <input
                  type="number"
                  min={1}
                  max={10000}
                  value={dailyLimitPerUser}
                  onChange={(e) => setDailyLimitPerUser(Number(e.target.value))}
                  required
                  className="w-full rounded-lg border border-border bg-white px-3 py-2 text-sm text-foreground focus:outline-none focus:ring-2 focus:ring-primary/30"
                />
                <p className="text-[11px] text-muted">
                  Vượt ngưỡng sẽ trả HTTP 429 và ghi log BLOCKED
                </p>
              </div>

              {/* Practice Question Seconds */}
              <div className="space-y-1.5">
                <label className="block text-sm font-medium text-foreground">
                  Thời gian trả lời / câu hỏi phỏng vấn (giây)
                </label>
                <input
                  type="number"
                  min={60}
                  max={900}
                  value={practiceQuestionSeconds}
                  onChange={(e) => setPracticeQuestionSeconds(Number(e.target.value))}
                  required
                  className="w-full rounded-lg border border-border bg-white px-3 py-2 text-sm text-foreground focus:outline-none focus:ring-2 focus:ring-primary/30"
                />
                <div className="flex flex-wrap items-center gap-1.5 pt-0.5">
                  {[
                    { sec: 180, label: "3 phút" },
                    { sec: 240, label: "4 phút" },
                    { sec: 300, label: "5 phút" },
                    { sec: 420, label: "7 phút" },
                    { sec: 600, label: "10 phút" },
                  ].map((preset) => (
                    <button
                      key={preset.sec}
                      type="button"
                      onClick={() => setPracticeQuestionSeconds(preset.sec)}
                      className={`text-[11px] px-2 py-0.5 rounded-md border transition-colors ${
                        practiceQuestionSeconds === preset.sec
                          ? "bg-primary-light text-primary border-primary/40 font-medium"
                          : "bg-slate-50 text-muted border-border hover:text-foreground"
                      }`}
                    >
                      {preset.label}
                    </button>
                  ))}
                </div>
                <p className="text-[11px] text-muted">
                  Áp dụng ngay cho câu hỏi mới trong Luyện phỏng vấn &amp; Phỏng vấn với AI (60 – 900 giây)
                </p>
              </div>

              {/* Practice Daily Limit */}
              <div className="space-y-1.5">
                <label className="block text-sm font-medium text-foreground">
                  Hạn mức buổi luyện phỏng vấn / người / ngày
                </label>
                <input
                  type="number"
                  min={1}
                  max={50}
                  value={practiceDailyLimit}
                  onChange={(e) => setPracticeDailyLimit(Number(e.target.value))}
                  required
                  className="w-full rounded-lg border border-border bg-white px-3 py-2 text-sm text-foreground focus:outline-none focus:ring-2 focus:ring-primary/30"
                />
                <p className="text-[11px] text-muted">
                  Số phiên luyện phỏng vấn AI tối đa mỗi ngày (1 – 50 phiên)
                </p>
              </div>

              {/* Draft Daily Limit */}
              <div className="space-y-1.5">
                <label className="block text-sm font-medium text-foreground">
                  Hạn mức viết nháp CV bằng AI / người / ngày
                </label>
                <input
                  type="number"
                  min={1}
                  max={200}
                  value={draftDailyLimit}
                  onChange={(e) => setDraftDailyLimit(Number(e.target.value))}
                  required
                  className="w-full rounded-lg border border-border bg-white px-3 py-2 text-sm text-foreground focus:outline-none focus:ring-2 focus:ring-primary/30"
                />
                <p className="text-[11px] text-muted">
                  Số lượt AI hỗ trợ viết/góp ý CV tối đa mỗi ngày (1 – 200 lượt)
                </p>
              </div>

              {/* Draft Max Per CV */}
              <div className="space-y-1.5">
                <label className="block text-sm font-medium text-foreground">
                  Số bản nháp AI tối đa / CV
                </label>
                <input
                  type="number"
                  min={1}
                  max={20}
                  value={draftMaxPerCv}
                  onChange={(e) => setDraftMaxPerCv(Number(e.target.value))}
                  required
                  className="w-full rounded-lg border border-border bg-white px-3 py-2 text-sm text-foreground focus:outline-none focus:ring-2 focus:ring-primary/30"
                />
                <p className="text-[11px] text-muted">
                  Tự động dọn bản nháp cũ nhất khi vượt ngưỡng (1 – 20 bản)
                </p>
              </div>

              {/* Log Retention Days */}
              <div className="space-y-1.5">
                <label className="block text-sm font-medium text-foreground">
                  Thời gian lưu nhật ký AI (ngày)
                </label>
                <input
                  type="number"
                  min={7}
                  max={365}
                  value={logRetentionDays}
                  onChange={(e) => setLogRetentionDays(Number(e.target.value))}
                  required
                  className="w-full rounded-lg border border-border bg-white px-3 py-2 text-sm text-foreground focus:outline-none focus:ring-2 focus:ring-primary/30"
                />
                <p className="text-[11px] text-muted">
                  Tác vụ định kỳ lúc 03:00 tự động xóa nhật ký cũ hơn số ngày này (7 – 365 ngày)
                </p>
              </div>

              {/* Metadata */}
              <div className="space-y-1.5 rounded-lg border border-border bg-slate-50/70 p-3 text-xs text-muted">
                <div>
                  <span className="font-medium text-foreground">Cập nhật lần cuối:</span>{" "}
                  {config?.updatedAt ? new Date(config.updatedAt).toLocaleString("vi-VN") : "—"}
                </div>
                <div className="truncate">
                  <span className="font-medium text-foreground">Người cập nhật:</span>{" "}
                  {config?.updatedBy || "Hệ thống (mặc định)"}
                </div>
              </div>
            </div>

            <div className="flex items-center justify-end gap-3 pt-2 border-t border-border">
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
          </CardContent>
        </Card>
      </form>
    </div>
  );
};

export default AdminAiConfigPage;
