interface PeriodBarDatum {
  label: string;
  value: number;
  displayValue: string;
  secondary?: string;
}

interface PeriodBarsChartProps {
  data: ReadonlyArray<PeriodBarDatum>;
  emptyMessage: string;
  ariaLabel: string;
}

export function PeriodBarsChart({ data, emptyMessage, ariaLabel }: PeriodBarsChartProps) {
  if (data.length === 0) {
    return (
      <div className="rounded-container border border-dashed border-border bg-canvas p-6 text-center text-sm text-foreground-secondary">
        {emptyMessage}
      </div>
    );
  }

  const maxValue = data.reduce((max, d) => (d.value > max ? d.value : max), 0);

  return (
    <div className="overflow-x-auto">
      <div
        role="img"
        aria-label={ariaLabel}
        className="flex min-w-[320px] items-end gap-2 pt-4"
        style={{ minHeight: '160px' }}
      >
        {data.map((datum) => {
          const heightPct = maxValue > 0 ? Math.max(4, Math.round((datum.value / maxValue) * 100)) : 4;
          const tooltip = datum.secondary
            ? `${datum.label}: ${datum.displayValue} (${datum.secondary})`
            : `${datum.label}: ${datum.displayValue}`;
          return (
            <div
              key={datum.label}
              title={tooltip}
              className="flex flex-1 flex-col items-center gap-1.5 min-w-[28px]"
            >
              <span className="nums-tabular text-[10px] font-semibold text-foreground-secondary">
                {datum.displayValue}
              </span>
              <div className="flex h-28 w-full items-end justify-center rounded-t bg-surface-hover/50">
                <div
                  className="w-full max-w-[36px] rounded-t bg-primary transition-all"
                  style={{ height: `${datum.value > 0 ? heightPct : 0}%` }}
                />
              </div>
              <span className="truncate text-[10px] text-foreground-muted">{datum.label}</span>
            </div>
          );
        })}
      </div>
    </div>
  );
}
