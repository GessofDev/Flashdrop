interface SimpleBarListProps {
  items: ReadonlyArray<{ label: string; value: number; displayValue?: string }>;
  emptyMessage: string;
}

export function SimpleBarList({ items, emptyMessage }: SimpleBarListProps) {
  if (items.length === 0) {
    return (
      <p className="rounded-container border border-dashed border-border bg-canvas p-4 text-center text-sm text-foreground-secondary">
        {emptyMessage}
      </p>
    );
  }

  const maxValue = items.reduce((max, item) => (item.value > max ? item.value : max), 0);

  return (
    <ul className="space-y-2.5">
      {items.map((item) => {
        const widthPct = maxValue > 0 ? Math.max(2, Math.round((item.value / maxValue) * 100)) : 0;
        return (
          <li key={item.label} className="space-y-1">
            <div className="flex items-center justify-between gap-2 text-xs">
              <span className="truncate font-medium text-foreground">{item.label}</span>
              <span className="nums-tabular shrink-0 font-semibold text-foreground-secondary">
                {item.displayValue ?? item.value}
              </span>
            </div>
            <div className="h-2 w-full overflow-hidden rounded-full bg-surface-hover">
              <div
                className="h-full rounded-full bg-primary transition-all"
                style={{ width: `${item.value > 0 ? widthPct : 0}%` }}
              />
            </div>
          </li>
        );
      })}
    </ul>
  );
}
