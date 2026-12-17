-- 申請番号（A- と連番）を同時登録でも重複させないため、PostgreSQL のシーケンスで採番する。
-- nextval はロールバックしても戻らない（欠番はあり得る）が、同じ値は返さない。
-- 6桁未満はアプリ側でゼロ埋めする。lpad は指定長を超えると切り捨てるので、ここでは使わない。
CREATE SEQUENCE application_no_seq AS BIGINT START WITH 1 INCREMENT BY 1;
