-- Housekeeping found in the 2026-12-02 review.

-- messages_family_id_desc_idx (chat_v2) is identical to messages_family_id_idx (family_core).
drop index if exists public.messages_family_id_desc_idx;

-- messages.kind now points at message_kinds; index it so changes there do not scan messages.
create index if not exists messages_kind_idx on public.messages (kind);

-- A family member may rename the family, but never change its invite code or creator.
revoke update on public.families from authenticated;
grant update (name) on public.families to authenticated;

-- A profile owner edits only these columns; id and created_at stay fixed.
revoke update on public.profiles from authenticated;
grant update (name, phone, color, avatar, last_seen_at) on public.profiles to authenticated;
