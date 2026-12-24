select eje1_0.id,eje1_0.created_at,eje1_0.description,eje1_0.expired_at,eje1_0.google_form_url,eje1_0.started_at,eje1_0.status,eje1_0.sub_title,eje1_0.thumbnail_url,eje1_0.title,eje1_0.type,eje1_0.updated_at,eje1_0.visibility from event eje1_0 where eje1_0.id=? for update of eje1_0
select mje1_0.id,mje1_0.created_at,mje1_0.email,mje1_0.email_verified,mje1_0.is_tester,mje1_0.member_id,mje1_0.nickname,mje1_0.password,mje1_0.profile_image,mje1_0.provider,mje1_0.role_id,mje1_0.social_id,mje1_0.updated_at from member mje1_0 where mje1_0.member_id in (?,?)
select epje1_0.id,epje1_0.created_at,epje1_0.event_id,epje1_0.member_id,epje1_0.updated_at from event_participation epje1_0 where epje1_0.event_id=? order by epje1_0.id
select ewje1_0.id,ewje1_0.acceptance_speech,ewje1_0.created_at,ewje1_0.event_id,ewje1_0.participation_id,ewje1_0.updated_at from event_winner ewje1_0 where ewje1_0.event_id=?
select ewje1_0.id,ewje1_0.acceptance_speech,ewje1_0.created_at,ewje1_0.event_id,ewje1_0.participation_id,ewje1_0.updated_at from event_winner ewje1_0 where ewje1_0.participation_id in (?)
delete from event_winner where id=?
select epje1_0.id,epje1_0.created_at,epje1_0.event_id,epje1_0.member_id,epje1_0.updated_at from event_participation epje1_0 where epje1_0.id in (?)
delete from event_participation where id=?
insert into event_participation (created_at,event_id,member_id,updated_at) values (?,?,?,?)
select eje1_0.id,eje1_0.created_at,eje1_0.description,eje1_0.expired_at,eje1_0.google_form_url,eje1_0.started_at,eje1_0.status,eje1_0.sub_title,eje1_0.thumbnail_url,eje1_0.title,eje1_0.type,eje1_0.updated_at,eje1_0.visibility from event eje1_0 where eje1_0.id in (?)
select epje1_0.id,epje1_0.created_at,epje1_0.event_id,epje1_0.member_id,epje1_0.updated_at from event_participation epje1_0 where epje1_0.id in (?)
insert into event_winner (acceptance_speech,created_at,event_id,participation_id,updated_at) values (?,?,?,?,?)
