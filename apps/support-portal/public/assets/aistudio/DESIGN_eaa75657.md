---
name: FlashDrop Operations Command
colors:
  surface: '#f8f9ff'
  surface-dim: '#cbdbf5'
  surface-bright: '#f8f9ff'
  surface-container-lowest: '#ffffff'
  surface-container-low: '#eff4ff'
  surface-container: '#e5eeff'
  surface-container-high: '#dce9ff'
  surface-container-highest: '#d3e4fe'
  on-surface: '#0b1c30'
  on-surface-variant: '#514535'
  inverse-surface: '#213145'
  inverse-on-surface: '#eaf1ff'
  outline: '#837562'
  outline-variant: '#d5c4ae'
  surface-tint: '#805600'
  primary: '#805600'
  on-primary: '#ffffff'
  primary-container: '#ca8a04'
  on-primary-container: '#422a00'
  inverse-primary: '#ffba46'
  secondary: '#565e74'
  on-secondary: '#ffffff'
  secondary-container: '#dae2fd'
  on-secondary-container: '#5c647a'
  tertiary: '#0053db'
  on-tertiary: '#ffffff'
  tertiary-container: '#6b91ff'
  on-tertiary-container: '#002874'
  error: '#ba1a1a'
  on-error: '#ffffff'
  error-container: '#ffdad6'
  on-error-container: '#93000a'
  primary-fixed: '#ffddb0'
  primary-fixed-dim: '#ffba46'
  on-primary-fixed: '#281800'
  on-primary-fixed-variant: '#614000'
  secondary-fixed: '#dae2fd'
  secondary-fixed-dim: '#bec6e0'
  on-secondary-fixed: '#131b2e'
  on-secondary-fixed-variant: '#3f465c'
  tertiary-fixed: '#dbe1ff'
  tertiary-fixed-dim: '#b4c5ff'
  on-tertiary-fixed: '#00174b'
  on-tertiary-fixed-variant: '#003ea8'
  background: '#f8f9ff'
  on-background: '#0b1c30'
  surface-variant: '#d3e4fe'
typography:
  headline-xl:
    fontFamily: Hanken Grotesk
    fontSize: 32px
    fontWeight: '700'
    lineHeight: 40px
    letterSpacing: -0.02em
  headline-lg:
    fontFamily: Hanken Grotesk
    fontSize: 24px
    fontWeight: '600'
    lineHeight: 32px
    letterSpacing: -0.015em
  headline-md:
    fontFamily: Hanken Grotesk
    fontSize: 20px
    fontWeight: '600'
    lineHeight: 28px
    letterSpacing: -0.01em
  headline-sm:
    fontFamily: Hanken Grotesk
    fontSize: 16px
    fontWeight: '600'
    lineHeight: 24px
  body-lg:
    fontFamily: Inter
    fontSize: 16px
    fontWeight: '400'
    lineHeight: 24px
  body-md:
    fontFamily: Inter
    fontSize: 14px
    fontWeight: '400'
    lineHeight: 20px
  body-sm:
    fontFamily: Inter
    fontSize: 12px
    fontWeight: '400'
    lineHeight: 16px
  label-md:
    fontFamily: Inter
    fontSize: 13px
    fontWeight: '500'
    lineHeight: 16px
  label-sm:
    fontFamily: Inter
    fontSize: 11px
    fontWeight: '500'
    lineHeight: 14px
    letterSpacing: 0.02em
  data-mono-md:
    fontFamily: JetBrains Mono
    fontSize: 13px
    fontWeight: '500'
    lineHeight: 18px
  data-mono-sm:
    fontFamily: JetBrains Mono
    fontSize: 11px
    fontWeight: '500'
    lineHeight: 14px
rounded:
  sm: 0.125rem
  DEFAULT: 0.25rem
  md: 0.375rem
  lg: 0.5rem
  xl: 0.75rem
  full: 9999px
spacing:
  gutter: 1rem
  gutter-lg: 1.5rem
  margin: 1rem
  margin-lg: 2rem
  space-xs: 0.25rem
  space-sm: 0.5rem
  space-md: 0.75rem
  space-lg: 1rem
  space-xl: 1.5rem
---

## Brand & Style
The design system delivers an industrial-grade, mission-critical operations dashboard engineered for dispatch controllers, logistics managers, and merchant operations teams. The aesthetic pairs the meticulous clarity of modern enterprise data tooling with the focused urgency of live on-demand delivery logistics.

Visual tone:
- **Pragmatic & Focused:** Eliminates decorative artifacts to prioritize live delivery telemetry, throughput metrics, and exception alerting.
- **Controlled Urgency:** Leverages a vivid warm amber accent to highlight active dispatch states and real-time intervention triggers without inducing operational alarm fatigue.
- **High-Information Density:** Uses tight vertical metrics, hairline framing, and clear contrast ratios to support rapid visual scanning over hours of continuous duty.

## Colors
The system employs a high-contrast slate framework paired with purpose-driven semantic indicators. Surfaces remain bright and neutral to ensure uninterrupted legibility across multi-monitor setups.

Color roles:
- **Base Surfaces:** Canvas default `#F8FAFC`, card and panel surfaces `#FFFFFF`, muted inset wells `#F1F5F9`.
- **Structural Separators:** Subtle borders `#E2E8F0`, high-emphasis dividers `#CBD5E1`.
- **Typography:** Display and primary data `#0F172A`, secondary metrics and meta text `#334155`, inactive/helper text `#64748B`.
- **Primary Accent (Warm Amber / Energy):** Active interactive triggers `#CA8A04`, active hover `#A16207`, soft alert container fills `#FEF08A` (tinted with `#713F12` for accessible text).
- **Logistics Status Roles:**
  - *Completed / Active:* `#059669` (text/border), `#ECFDF5` (badge fill).
  - *In Transit / Assigned:* `#2563EB` (text/border), `#EFF6FF` (badge fill).
  - *Delayed / Pending Review:* `#D97706` (text/border), `#FFFBEB` (badge fill).
  - *Incident / Cancelled / Suspended:* `#E11D48` (text/border), `#FFF1F2` (badge fill).
- **Currency Data Display:** Chilean Peso values (`$XX.XXX CLP`) inherit `#0F172A` with medium weight tabular formatting to prevent layout jitter during live value refreshes.

## Typography
The system uses **Hanken Grotesk** for clean corporate authority in headings, **Inter** for dense transactional interfaces, and **JetBrains Mono** for tracking IDs, timestamps, dispatch codes, and CLP pricing strings.

Guidelines:
- All financial balances and Chilean Peso figures must use `font-variant-numeric: tabular-nums` to guarantee vertical alignment in lists and tables.
- Order IDs (e.g., `#CLP-8921-X`) and real-time GPS coordinates use `data-mono-sm` for crisp character differentiation.
- Section titles prioritize `headline-md` and `headline-sm` to maintain compact vertical rhythms.

## Layout & Spacing
The layout follows a fluid-responsive enterprise container model structured around a persistent collapsible left navigation drawer (64px collapsed, 240px expanded) and a multi-pane operational workbench.

Grid and reflow behavior:
- **Desktop (1280px+):** Fluid 12-column grid with 1.5rem margins and gutters. Supports side-by-side data tables and real-time Santiago dispatch map views.
- **Tablet / Small Monitor (1024px - 1279px):** 8-column layout. Secondary inspector panels collapse into sliding right sheets.
- **Compact Viewport (<1024px):** Single-column stacked mode with sticky top KPI indicators and horizontal scrolling data grids for rapid triage.
- **Internal Density:** Table rows and compact stat displays use `space-xs` and `space-sm` vertical padding to ensure at least 18–22 order entries remain visible per screen without pagination.

## Elevation & Depth
Depth is produced through flat structural borders and restrained, functional ambient shadows, avoiding heavy diffusion or soft blurs.

Elevation levels:
- **Level 0 (Canvas Base):** Background `#F8FAFC` without border or shadow.
- **Level 1 (Cards, Modules, Tables):** White surface `#FFFFFF` bounded by a 1px solid border `#E2E8F0` and subtle settling shadow (`0 1px 2px 0 rgba(15, 23, 42, 0.05)`).
- **Level 2 (Hovered Rows, Popovers, Dropdowns):** `#FFFFFF` with border `#CBD5E1` and lift shadow (`0 4px 6px -1px rgba(15, 23, 42, 0.08), 0 2px 4px -2px rgba(15, 23, 42, 0.04)`).
- **Level 3 (Modal Sheets, Critical Incident Alerts):** `#FFFFFF` framed by `#94A3B8` and focused shadow (`0 20px 25px -5px rgba(15, 23, 42, 0.12), 0 8px 10px -6px rgba(15, 23, 42, 0.06)`).

## Shapes
A controlled, geometric `Soft` radius architecture maintains an engineered, functional appearance.

Geometry rules:
- Interactive inputs, buttons, table cells, and badges maintain `0.25rem` (4px) corner rounding.
- Dashboard cards, modal sheets, and floating filter bars scale to `0.5rem` (8px).
- Status pill chips and active avatar indicators use fully rounded geometries to contrast against rectangular data modules.

## Components

### Buttons
- **Primary:** Background `#CA8A04`, label `#FFFFFF` (semibold), hover `#A16207`, active `#854D0E`. Rounded 4px, height 36px (dense) or 40px (default).
- **Secondary:** Surface `#FFFFFF`, border 1px solid `#CBD5E1`, text `#0F172A`. Hover `#F8FAFC` with border `#94A3B8`.
- **Destructive:** Border and text `#E11D48`, hover background `#FFF1F2`.

### Enterprise Data Tables
- **Header:** Background `#F8FAFC`, bottom border 1px solid `#E2E8F0`, labels in `label-sm` (`#64748B`, uppercase tracking).
- **Rows:** Alternating subtle tint on hover (`#F1F5F9`), cell height 44px, bottom border 1px solid `#F1F5F9`.
- **Numeric & Pricing Alignment:** Right-aligned columns utilizing `data-mono-md` for amounts formatted in Chilean Pesos (e.g., `$14.990 CLP`).

### Status Badges & Chips
- Inline labels displaying delivery status (`En Tránsito`, `Entregado`, `Atrasado`, `Alerta`):
  - Height 22px, border radius 9999px, padding 2px 8px.
  - Border 1px solid with matching 10% background tint and 90% text tone to satisfy WCAG AAA standards.

### Stat Cards
- Container with 1px border `#E2E8F0`, 16px internal padding.
- Top row: Metric name in `label-sm` with a secondary trend badge (`+4.2%`).
- Bottom row: Headline numerical metric in `headline-lg` (`Hanken Grotesk`) paired with a micro-caption.

### Inputs & Filters
- Clean inputs with 1px solid `#CBD5E1`, inset padding 8px 12px, placeholder `#94A3B8`. Focused ring: 2px solid `#EAB308` with zero shadow offset.

### Role Selector Tabs
- Segmented pills wrapped in `#F1F5F9`:
  - Inactive state: `#475569` text, transparent background.
  - Active selection: `#FFFFFF` background with 1px border `#E2E8F0`, `#0F172A` text, and subtle elevation shadow.