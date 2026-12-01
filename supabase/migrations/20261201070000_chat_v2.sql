-- Family chat v2: replies, recall, read positions, voice and file attachments.
-- Attachment details (path, size, duration, file name, mime) live in messages.meta so new
-- message kinds can be added later without schema changes.

alter table public.messages
  add column if not exists reply_to bigint references public.messages(id) on delete set null,
  add column if not exists recalled_at timestamptz;

-- Paging newest-first inside one family, and finding replies.
create index if not exists messages_family_id_desc_idx on public.messages (family_id, id desc);
create index if not exists messages_reply_to_idx on public.messages (reply_to) where reply_to is not null;

-- Where each member has read up to, for unread badges.
create table if not exists public.message_reads (
  family_id uuid not null references public.families(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade,
  last_read_id bigint not null default 0,
  updated_at timestamptz not null default now(),
  primary key (family_id, user_id)
);
create index if not exists message_reads_user_idx on public.message_reads (user_id);
alter table public.message_reads enable row level security;

create policy "reads: family read" on public.message_reads
  for select to authenticated using (family_id = (select public.my_family()));
create policy "reads: own upsert" on public.message_reads
  for insert to authenticated with check (user_id = (select auth.uid()) and family_id = (select public.my_family()));
create policy "reads: own update" on public.message_reads
  for update to authenticated using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()) and family_id = (select public.my_family()));

-- Recall your own message within 2 minutes: the row stays (so replies keep their place) but its content is cleared.
create or replace function public.recall_message(mid bigint)
returns void
language plpgsql
security definer
set search_path = ''
as $$
begin
  update public.messages
     set recalled_at = now(), body = '', meta = '{}'::jsonb, image_path = null
   where id = mid
     and user_id = (select auth.uid())
     and recalled_at is null
     and created_at > now() - interval '2 minutes';
  if not found then
    raise exception 'too_late' using errcode = 'P0001';
  end if;
end;
$$;
revoke all on function public.recall_message(bigint) from public, anon;
grant execute on function public.recall_message(bigint) to authenticated;

-- Search inside your own family's chat (text messages and file names), newest first.
create or replace function public.search_messages(q text, before_id bigint default null, max_rows int default 40)
returns setof public.messages
language sql
stable
security invoker
set search_path = ''
as $$
  select m.* from public.messages m
   where m.family_id = (select public.my_family())
     and m.recalled_at is null
     and (before_id is null or m.id < before_id)
     and length(trim(q)) > 0
     and (m.body ilike '%' || replace(replace(trim(q), '%', '\%'), '_', '\_') || '%'
          or (m.kind = 'file' and m.meta->>'name' ilike '%' || replace(replace(trim(q), '%', '\%'), '_', '\_') || '%'))
   order by m.id desc
   limit least(greatest(max_rows, 1), 100);
$$;
grant execute on function public.search_messages(text, bigint, int) to authenticated;

-- One private bucket for everything sent in a family chat: photos, voice and files.
-- Paths: <family_id>/<yyyy-MM>/<uuid>.<ext>
insert into storage.buckets (id, name, public, file_size_limit)
values ('chat-media', 'chat-media', false, 20971520)
on conflict (id) do update set file_size_limit = excluded.file_size_limit;

create policy "chat-media: family read" on storage.objects
  for select to authenticated
  using (bucket_id = 'chat-media' and (storage.foldername(name))[1] = (select public.my_family())::text);
create policy "chat-media: family upload" on storage.objects
  for insert to authenticated
  with check (bucket_id = 'chat-media' and (storage.foldername(name))[1] = (select public.my_family())::text);
create policy "chat-media: delete own" on storage.objects
  for delete to authenticated
  using (bucket_id = 'chat-media' and owner = (select auth.uid()));

-- Storage use per bucket, for the owner to keep an eye on the free-tier limit.
create or replace function public.storage_usage()
returns table (bucket text, files bigint, bytes bigint)
language sql
stable
security definer
set search_path = ''
as $$
  select bucket_id, count(*), coalesce(sum((metadata->>'size')::bigint), 0)
    from storage.objects group by bucket_id;
$$;
revoke all on function public.storage_usage() from public, anon, authenticated;
