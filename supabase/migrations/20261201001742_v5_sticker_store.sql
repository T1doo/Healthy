-- Backfilled from the live database.

-- Official sticker packs: uploaded by the app owner in the dashboard, installed by users in the app.
create table public.sticker_packs (
  id uuid primary key default gen_random_uuid(),
  name text not null,
  description text not null default '',
  cover_path text,
  published boolean not null default false,
  sort int not null default 0,
  created_at timestamptz not null default now()
);
create table public.pack_stickers (
  id uuid primary key default gen_random_uuid(),
  pack_id uuid not null references public.sticker_packs(id) on delete cascade,
  path text not null,
  name text not null default '',
  sort int not null default 0
);
create index pack_stickers_pack_idx on public.pack_stickers (pack_id, sort);
create table public.user_packs (
  user_id uuid not null references auth.users(id) on delete cascade,
  pack_id uuid not null references public.sticker_packs(id) on delete cascade,
  installed_at timestamptz not null default now(),
  primary key (user_id, pack_id)
);
create index user_packs_pack_idx on public.user_packs (pack_id);

alter table public.sticker_packs enable row level security;
alter table public.pack_stickers enable row level security;
alter table public.user_packs enable row level security;
create policy "packs: read published" on public.sticker_packs for select to authenticated using (published);
create policy "pack stickers: read published" on public.pack_stickers for select to authenticated
  using (pack_id in (select id from public.sticker_packs where published));
create policy "user packs: own read" on public.user_packs for select to authenticated using (user_id = (select auth.uid()));
create policy "user packs: install" on public.user_packs for insert to authenticated
  with check (user_id = (select auth.uid()) and pack_id in (select id from public.sticker_packs where published));
create policy "user packs: uninstall" on public.user_packs for delete to authenticated using (user_id = (select auth.uid()));

-- Pack files: readable by signed-in users; only the dashboard (service role) uploads.
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('sticker-packs', 'sticker-packs', false, 2097152, array['image/jpeg','image/png','image/webp','image/gif'])
on conflict (id) do nothing;
create policy "sticker packs: signed-in read" on storage.objects for select to authenticated using (bucket_id = 'sticker-packs');
