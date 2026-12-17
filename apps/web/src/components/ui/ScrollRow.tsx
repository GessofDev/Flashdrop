import { useCallback, useEffect, useRef, useState } from 'react';
import type { ReactNode } from 'react';

export interface ScrollRowProps {
  children: ReactNode;
  /** Classes of the row that scrolls. */
  className?: string;
  /** Classes of the outer box. */
  outerClassName?: string;
  /** Background of the fade, to match the bar it sits on. */
  fadeFromClassName?: string;
}

/**
 * Row that scrolls sideways and says so.
 *
 * On a phone the tabs of the store, the courier and the categories did not
 * fit, and nothing told the person there was more to the right (QA de casos
 * de borde, M13). When the row overflows, a fade and an arrow show at the
 * edge with more content; the arrow scrolls the row.
 */
export function ScrollRow({
  children,
  className = '',
  outerClassName = '',
  fadeFromClassName = 'from-surface',
}: ScrollRowProps) {
  const ref = useRef<HTMLDivElement>(null);
  const [more, setMore] = useState({ left: false, right: false });

  const measure = useCallback(() => {
    const row = ref.current;

    if (row === null) {
      return;
    }

    const left = row.scrollLeft > 4;
    const right = row.scrollLeft + row.clientWidth < row.scrollWidth - 4;

    setMore((current) =>
      current.left === left && current.right === right ? current : { left, right },
    );
  }, []);

  useEffect(() => {
    const row = ref.current;

    if (row === null) {
      return undefined;
    }

    measure();
    row.addEventListener('scroll', measure, { passive: true });
    window.addEventListener('resize', measure);

    const observer =
      typeof ResizeObserver === 'undefined' ? null : new ResizeObserver(() => measure());
    observer?.observe(row);

    return () => {
      row.removeEventListener('scroll', measure);
      window.removeEventListener('resize', measure);
      observer?.disconnect();
    };
  }, [measure]);

  const scrollBy = (direction: 1 | -1): void => {
    const row = ref.current;

    row?.scrollBy?.({ left: direction * row.clientWidth * 0.7, behavior: 'smooth' });
  };

  const arrowClasses =
    'absolute top-1/2 z-10 flex h-8 w-8 -translate-y-1/2 items-center justify-center rounded-full border border-border bg-surface text-base font-bold text-foreground shadow-card';

  return (
    <div className={`relative min-w-0 ${outerClassName}`}>
      <div ref={ref} className={`overflow-x-auto ${className}`}>
        {children}
      </div>

      {more.left ? (
        <>
          <div
            aria-hidden="true"
            className={`pointer-events-none absolute inset-y-0 left-0 w-10 bg-linear-to-r ${fadeFromClassName} to-transparent`}
          />
          <button
            type="button"
            aria-label="Ver opciones anteriores"
            className={`${arrowClasses} left-0`}
            onClick={() => scrollBy(-1)}
          >
            ‹
          </button>
        </>
      ) : null}

      {more.right ? (
        <>
          <div
            aria-hidden="true"
            className={`pointer-events-none absolute inset-y-0 right-0 w-10 bg-linear-to-l ${fadeFromClassName} to-transparent`}
          />
          <button
            type="button"
            aria-label="Ver más opciones"
            className={`${arrowClasses} right-0`}
            onClick={() => scrollBy(1)}
          >
            ›
          </button>
        </>
      ) : null}
    </div>
  );
}
