-- =====================================================================
-- V7 - Bind target_email to email_change_tokens so confirmation cannot
-- substitute an unverified destination email address.
-- =====================================================================
alter table public.email_change_tokens
  add column target_email text;
