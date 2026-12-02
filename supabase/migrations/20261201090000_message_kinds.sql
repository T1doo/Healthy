-- Family chat v2 message kinds: 豚豚's answers (ai), voice messages and files, plus a reserved "system" kind.
-- Kinds are validated by a lookup table instead of a fixed list, so adding one later is a single insert.
create table if not exists public.message_kinds (kind text primary key);
insert into public.message_kinds (kind) values
  ('text'), ('image'), ('checkin'), ('sticker'), ('todo'), ('ai'), ('voice'), ('file'), ('system')
on conflict do nothing;
alter table public.message_kinds enable row level security;
create policy "message kinds are public" on public.message_kinds for select using (true);

alter table public.messages drop constraint if exists messages_kind_check;
alter table public.messages add constraint messages_kind_fk foreign key (kind) references public.message_kinds (kind);
