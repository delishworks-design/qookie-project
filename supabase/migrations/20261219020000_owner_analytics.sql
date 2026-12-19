-- KAPEtid Owner Business Analytics (full DB)
-- Stores owner-editable costing/expense/target config and costing history.
-- Uses same Supabase project / auth users as POS.

create table if not exists public.kapetid_analytics_config (
  user_id uuid primary key references auth.users(id) on delete cascade,
  doc jsonb not null default '{}'::jsonb,
  updated_at timestamptz not null default now()
);

create table if not exists public.kapetid_cost_snapshots (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  snapshot jsonb not null,
  reason text,
  created_at timestamptz not null default now()
);

create index if not exists kapetid_cost_snapshots_user_created_idx
  on public.kapetid_cost_snapshots (user_id, created_at desc);

alter table public.kapetid_analytics_config enable row level security;
alter table public.kapetid_cost_snapshots enable row level security;

drop policy if exists "kapetid_analytics_config_owner" on public.kapetid_analytics_config;
create policy "kapetid_analytics_config_owner"
  on public.kapetid_analytics_config
  for all
  using (auth.uid() = user_id)
  with check (auth.uid() = user_id);

drop policy if exists "kapetid_cost_snapshots_owner" on public.kapetid_cost_snapshots;
create policy "kapetid_cost_snapshots_owner"
  on public.kapetid_cost_snapshots
  for all
  using (auth.uid() = user_id)
  with check (auth.uid() = user_id);

create or replace function public.kapetid_touch_updated_at()
returns trigger language plpgsql as $$
begin
  new.updated_at = now();
  return new;
end $$;

drop trigger if exists kapetid_analytics_config_touch on public.kapetid_analytics_config;
create trigger kapetid_analytics_config_touch
before update on public.kapetid_analytics_config
for each row execute function public.kapetid_touch_updated_at();
