import {
  createContext,
  type ReactNode,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
} from "react";

export type Locale = "en" | "zh-CN";

const STORAGE_KEY = "springagentops.locale";

const en = {
  "app.skip": "Skip to trace data",
  "app.product": "Trace console",
  "app.surface": "Investigation workspace",
  "app.language": "Interface language",
  "app.english": "English",
  "app.chinese": "中文",
  "nav.label": "Project navigation",
  "nav.menu": "Open project navigation",
  "nav.close": "Close project navigation",
  "nav.project": "Current project",
  "nav.overview": "Overview",
  "nav.observability": "Observability",
  "nav.traces": "Traces",
  "nav.evaluation": "Evaluation",
  "nav.datasets": "Datasets",
  "nav.suites": "Suites",
  "nav.runs": "Runs",
  "nav.comparisons": "Comparisons",
  "nav.qualityGates": "Quality gates",
  "nav.integrations": "Integrations",
  "nav.github": "GitHub",
  "nav.governance": "Governance",
  "nav.projectSettings": "Project settings",
  "nav.apiKeys": "API keys",
  "nav.securityPolicy": "Security policy",
  "nav.audit": "Audit log",
  "list.project": "Project",
  "list.title": "Trace signals",
  "list.subtitle": "Find the execution that drifted, then follow every decision in time.",
  "list.windowLabel": "Default window",
  "list.windowValue": "Last 24 hours",
  "filters.label": "Trace filters",
  "filters.from": "From UTC",
  "filters.to": "To UTC",
  "filters.now": "Now",
  "filters.status": "Status",
  "filters.anyStatus": "Any status",
  "filters.environment": "Environment",
  "filters.service": "Service",
  "filters.agent": "Agent",
  "filters.model": "Model",
  "filters.tool": "Tool",
  "filters.minimumLatency": "Minimum latency",
  "filters.traceId": "Trace ID",
  "filters.apply": "Apply filters",
  "loading.traces": "Loading traces",
  "loading.detail": "Loading trace detail",
  "empty.signal": "No signal returned",
  "empty.filteredTitle": "No traces match these filters",
  "empty.windowTitle": "No traces in this window",
  "empty.filteredBody": "Clear a filter or widen the time window.",
  "empty.windowBody": "Widen the time window or verify that trace ingestion is connected.",
  "results.label": "Trace results",
  "results.count": "{count} traces",
  "results.order": "Newest signal first",
  "results.started": "Started",
  "results.serviceTrace": "Service / trace",
  "results.agent": "Agent",
  "results.status": "Status",
  "results.latency": "Latency",
  "results.tokens": "Tokens",
  "results.cost": "Cost",
  "results.unknownService": "Unknown service",
  "results.loadingMore": "Loading…",
  "results.loadMore": "Load next 50 traces",
  "status.ok": "OK",
  "status.error": "Error",
  "status.unset": "Unset",
  "detail.allTraces": "All traces",
  "detail.fallbackTitle": "Trace detail",
  "detail.status": "Status",
  "detail.duration": "Duration",
  "detail.spans": "Spans",
  "detail.completion": "Completion",
  "detail.complete": "Complete",
  "detail.partial": "Partial",
  "detail.execution": "Trace execution",
  "detail.executionTree": "Execution tree",
  "detail.sharedTimeline": "Shared trace timeline",
  "detail.spanTree": "Span execution tree",
  "detail.selectWaterfall": "Select waterfall span {name}",
  "detail.orphanShort": "Orphan span",
  "detail.inProgress": "In progress",
  "inspector.label": "Span inspector",
  "inspector.close": "Close span inspector",
  "inspector.selected": "Selected span",
  "inspector.spanKind": "{type} span",
  "inspector.orphanTitle": "Orphan span",
  "inspector.orphanBody": "Parent link is missing or cyclic; timing remains available.",
  "inspector.started": "Started",
  "inspector.model": "Model",
  "inspector.tool": "Tool",
  "inspector.error": "Error",
  "inspector.errorFallback": "Span reported an error.",
  "inspector.attributes": "Attributes",
  "inspector.noAttributes": "No attributes recorded.",
  "inspector.capturedContent": "Captured content",
  "inspector.privacy": "Loaded only when requested. Content is never stored by this console.",
  "content.input": "Input",
  "content.output": "Output",
  "content.stackTrace": "Stack trace",
  "content.notCaptured": "Not captured",
  "content.capturedEmpty": "Captured, content is empty",
  "content.expired": "Expired by retention policy",
  "content.deleted": "Deleted by retention policy",
  "content.available": "Available on request",
  "content.load": "Load {name}",
  "content.loading": "Loading {name}…",
  "content.loadError": "Content could not be loaded.",
  "content.retry": "Retry content",
  "content.copy": "Copy sensitive content",
  "content.copyWarning": "Content may contain sensitive data. Copy only to an approved location.",
  "content.copyAnyway": "Copy anyway",
  "content.cancel": "Cancel",
  "error.signal": "Signal interrupted",
  "error.rateTitle": "Query rate limit reached",
  "error.rateBody": "Wait a moment, then retry this trace query.",
  "error.accessTitle": "Project access could not be verified",
  "error.accessBody": "Check your Project access, then return to the trace list.",
  "error.unavailableTitle": "Trace query is unavailable",
  "error.unavailableBody": "Shorten the time range or reload the query.",
  "error.retry": "Retry trace query",
} as const;

export type MessageKey = keyof typeof en;

const zh: Record<MessageKey, string> = {
  "app.skip": "跳转到 Trace 数据",
  "app.product": "Trace 控制台",
  "app.surface": "问题排查工作台",
  "app.language": "界面语言",
  "app.english": "English",
  "app.chinese": "中文",
  "nav.label": "项目导航",
  "nav.menu": "打开项目导航",
  "nav.close": "关闭项目导航",
  "nav.project": "当前项目",
  "nav.overview": "项目概览",
  "nav.observability": "可观测性",
  "nav.traces": "Trace",
  "nav.evaluation": "评测",
  "nav.datasets": "Dataset",
  "nav.suites": "Suite",
  "nav.runs": "Run",
  "nav.comparisons": "Baseline 对比",
  "nav.qualityGates": "质量门禁",
  "nav.integrations": "集成",
  "nav.github": "GitHub",
  "nav.governance": "治理",
  "nav.projectSettings": "项目设置",
  "nav.apiKeys": "API Key",
  "nav.securityPolicy": "安全策略",
  "nav.audit": "审计日志",
  "list.project": "项目",
  "list.title": "Trace 信号",
  "list.subtitle": "找到发生偏差的执行，然后沿时间线还原每一次决策。",
  "list.windowLabel": "默认时间范围",
  "list.windowValue": "最近 24 小时",
  "filters.label": "Trace 筛选条件",
  "filters.from": "开始时间（UTC）",
  "filters.to": "结束时间（UTC）",
  "filters.now": "现在",
  "filters.status": "状态",
  "filters.anyStatus": "全部状态",
  "filters.environment": "环境",
  "filters.service": "服务",
  "filters.agent": "Agent",
  "filters.model": "模型",
  "filters.tool": "工具",
  "filters.minimumLatency": "最低延迟",
  "filters.traceId": "Trace ID",
  "filters.apply": "应用筛选",
  "loading.traces": "正在加载 Trace",
  "loading.detail": "正在加载 Trace 详情",
  "empty.signal": "没有返回信号",
  "empty.filteredTitle": "没有符合筛选条件的 Trace",
  "empty.windowTitle": "当前时间范围内没有 Trace",
  "empty.filteredBody": "清除部分筛选条件，或扩大时间范围。",
  "empty.windowBody": "扩大时间范围，或确认 Trace 采集链路已经连接。",
  "results.label": "Trace 查询结果",
  "results.count": "{count} 条 Trace",
  "results.order": "最新信号优先",
  "results.started": "开始时间",
  "results.serviceTrace": "服务 / Trace",
  "results.agent": "Agent",
  "results.status": "状态",
  "results.latency": "延迟",
  "results.tokens": "Token",
  "results.cost": "成本",
  "results.unknownService": "未知服务",
  "results.loadingMore": "正在加载…",
  "results.loadMore": "再加载 50 条 Trace",
  "status.ok": "正常",
  "status.error": "错误",
  "status.unset": "未设置",
  "detail.allTraces": "全部 Trace",
  "detail.fallbackTitle": "Trace 详情",
  "detail.status": "状态",
  "detail.duration": "耗时",
  "detail.spans": "Span 数量",
  "detail.completion": "完整度",
  "detail.complete": "完整",
  "detail.partial": "不完整",
  "detail.execution": "Trace 执行过程",
  "detail.executionTree": "执行树",
  "detail.sharedTimeline": "共享 Trace 时间线",
  "detail.spanTree": "Span 执行树",
  "detail.selectWaterfall": "选择瀑布图 Span：{name}",
  "detail.orphanShort": "孤立 Span",
  "detail.inProgress": "执行中",
  "inspector.label": "Span 检查器",
  "inspector.close": "关闭 Span 检查器",
  "inspector.selected": "已选择的 Span",
  "inspector.spanKind": "{type} Span",
  "inspector.orphanTitle": "孤立 Span",
  "inspector.orphanBody": "父级链接缺失或存在循环；时间信息仍然可用。",
  "inspector.started": "开始时间",
  "inspector.model": "模型",
  "inspector.tool": "工具",
  "inspector.error": "错误",
  "inspector.errorFallback": "Span 报告了一个错误。",
  "inspector.attributes": "属性",
  "inspector.noAttributes": "没有记录属性。",
  "inspector.capturedContent": "采集内容",
  "inspector.privacy": "仅在请求时加载，控制台不会存储这些内容。",
  "content.input": "输入",
  "content.output": "输出",
  "content.stackTrace": "堆栈信息",
  "content.notCaptured": "未采集",
  "content.capturedEmpty": "已采集，但内容为空",
  "content.expired": "已根据保留策略过期",
  "content.deleted": "已根据保留策略删除",
  "content.available": "可按需加载",
  "content.load": "加载{name}",
  "content.loading": "正在加载{name}…",
  "content.loadError": "无法加载内容。",
  "content.retry": "重试加载",
  "content.copy": "复制敏感内容",
  "content.copyWarning": "内容可能包含敏感数据，请只复制到已批准的位置。",
  "content.copyAnyway": "仍要复制",
  "content.cancel": "取消",
  "error.signal": "信号中断",
  "error.rateTitle": "Trace 查询已达到速率限制",
  "error.rateBody": "请稍候，然后重新查询。",
  "error.accessTitle": "无法验证项目访问权限",
  "error.accessBody": "请检查项目访问权限，然后返回 Trace 列表。",
  "error.unavailableTitle": "Trace 查询暂时不可用",
  "error.unavailableBody": "请缩短时间范围或重新加载查询。",
  "error.retry": "重试 Trace 查询",
};

type Variables = Record<string, string | number>;

interface I18nValue {
  locale: Locale;
  setLocale: (locale: Locale) => void;
  t: (key: MessageKey, variables?: Variables) => string;
  formatDate: (value: string) => string;
  formatNumber: (value: number) => string;
}

const I18nContext = createContext<I18nValue | null>(null);

export function I18nProvider({ children }: { children: ReactNode }) {
  const [locale, setLocaleState] = useState<Locale>(detectLocale);

  useEffect(() => {
    document.documentElement.lang = locale;
  }, [locale]);

  const setLocale = useCallback((nextLocale: Locale) => {
    setLocaleState(nextLocale);
    try {
      window.localStorage.setItem(STORAGE_KEY, nextLocale);
    } catch {
      // Locale persistence is an enhancement; the interface still switches without storage.
    }
  }, []);

  const t = useCallback((key: MessageKey, variables: Variables = {}) => {
    const template = (locale === "zh-CN" ? zh : en)[key];
    return Object.entries(variables).reduce<string>(
      (copy, [name, value]) => copy.replaceAll(`{${name}}`, String(value)),
      template,
    );
  }, [locale]);

  const formatDate = useCallback((value: string) => new Intl.DateTimeFormat(
    locale === "zh-CN" ? "zh-CN" : "en-GB",
    { dateStyle: "medium", timeStyle: "medium", timeZone: "UTC" },
  ).format(new Date(value)), [locale]);

  const formatNumber = useCallback(
    (value: number) => value.toLocaleString(locale === "zh-CN" ? "zh-CN" : "en-US"),
    [locale],
  );

  const value = useMemo(
    () => ({ locale, setLocale, t, formatDate, formatNumber }),
    [formatDate, formatNumber, locale, setLocale, t],
  );

  return <I18nContext.Provider value={value}>{children}</I18nContext.Provider>;
}

export function useI18n() {
  const value = useContext(I18nContext);
  if (!value) throw new Error("useI18n must be used within I18nProvider");
  return value;
}

function detectLocale(): Locale {
  try {
    const stored = window.localStorage.getItem(STORAGE_KEY);
    if (stored === "en" || stored === "zh-CN") return stored;
  } catch {
    // Browser preference remains available when storage is blocked.
  }
  return navigator.language.toLowerCase().startsWith("zh") ? "zh-CN" : "en";
}
