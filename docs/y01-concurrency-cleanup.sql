begin;
drop function public.y01_set_card_title(uuid,uuid,text,text);
drop function assister_private.y01_set_card_title(uuid,uuid,text,text);
drop table assister_private.y01_operation_receipts;
commit;
