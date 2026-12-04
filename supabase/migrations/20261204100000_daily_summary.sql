-- 每日小结: every evening at 21:00 (Asia/Shanghai) 豚豚 posts a summary of everyone's day into
-- each family chat. The edge function `daily-summary` does the work; pg_cron only wakes it up.
--
-- Scaling: the cron job fires every 5 minutes from 21:00 to 21:55. Each run claims families that
-- have no summary yet for today (a few hundred at most per run), so many families are spread over
-- several runs, and a family whose run failed is simply picked up again by the next one.

-- Any member can turn the summary off for their family (on by default).
alter table public.families add column if not exists daily_summary boolean not null default true;
grant update (daily_summary) on public.families to authenticated;

-- One row per family per day: the claim, then the posted message. Only the server reads it.
create table if not exists public.daily_summaries (
  family_id uuid not null references public.families(id) on delete cascade,
  day date not null,
  claimed_at timestamptz not null default now(),
  message_id bigint references public.messages(id) on delete set null,
  -- 'pending' while a run works on it, then 'posted', 'empty' (nobody shared anything) or 'failed'
  status text not null default 'pending' check (status in ('pending', 'posted', 'empty', 'failed')),
  primary key (family_id, day)
);
create index if not exists daily_summaries_message_idx on public.daily_summaries (message_id);
alter table public.daily_summaries enable row level security;
revoke all on public.daily_summaries from anon, authenticated;

-- Claims up to max_rows families for the day and returns them. A family is claimable when it has
-- the summary on and no row for the day yet, or its claim failed in an earlier run (> 4 min ago,
-- so a failing family is retried once per cron run, not in a tight loop) or is stuck (> 10 min).
create or replace function public.claim_daily_summaries(for_day date, max_rows int default 200)
returns setof uuid
language plpgsql
security definer
set search_path = ''
as $$
begin
  return query
  insert into public.daily_summaries as d (family_id, day)
  select f.id, for_day
    from public.families f
   where f.daily_summary
     and not exists (
       select 1 from public.daily_summaries s
        where s.family_id = f.id and s.day = for_day
          and (s.status in ('posted', 'empty')
               or (s.status = 'pending' and s.claimed_at > now() - interval '10 minutes')
               or (s.status = 'failed' and s.claimed_at > now() - interval '4 minutes'))
     )
   order by f.id
   limit max_rows
  on conflict (family_id, day) do update
    set claimed_at = now(), status = 'pending'
    where (d.status = 'failed' and d.claimed_at <= now() - interval '4 minutes')
       or (d.status = 'pending' and d.claimed_at <= now() - interval '10 minutes')
  returning d.family_id;
end;
$$;
revoke all on function public.claim_daily_summaries(date, int) from public, anon, authenticated;
grant execute on function public.claim_daily_summaries(date, int) to service_role;

-- The schedule. 13:00-13:55 UTC is 21:00-21:55 in China. The anon key is the same public key the
-- app ships with; the function refuses to run before 21:00 and never posts twice for a day, so
-- calling it does nothing useful for anyone else.
create extension if not exists pg_cron with schema pg_catalog;
create extension if not exists pg_net with schema extensions;

do $$
begin
  perform cron.unschedule('daily-summary') where exists (select 1 from cron.job where jobname = 'daily-summary');
  perform cron.schedule(
    'daily-summary',
    '*/5 13 * * *',
    $job$
    select net.http_post(
      url := 'https://zgvpqujsglyutwolygtu.supabase.co/functions/v1/daily-summary',
      headers := jsonb_build_object(
        'Content-Type', 'application/json',
        'Authorization', 'Bearer eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6InpndnBxdWpzZ2x5dXR3b2x5Z3R1Iiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTYwMzc4MjMsImV4cCI6MjExMTYxMzgyM30.o9_14pyUzk8TPG2QoZuc_VjMYUsh4AsJnpckF9ITRPg'
      ),
      body := '{}'::jsonb,
      timeout_milliseconds := 150000
    );
    $job$
  );
end $$;
