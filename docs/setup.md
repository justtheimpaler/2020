create user user2 password 'pass2';
create database accounting with owner user2 template template0;
revoke connect on database accounting from public;

create user user3 password 'pass3';
create database sales with owner user3 template template0;
revoke connect on database sales from public;

create user emailuser1 password 'emailpass1';
create database email with owner emailuser1 template template0;
revoke connect on database email from public;

