create user user1 password 'pass1';
create database main with owner user1 template template0;
revoke connect on database main from public;

create user user2 password 'pass2';
create database accounting with owner user2 template template0;
revoke connect on database accounting from public;

create user user3 password 'pass3';
create database sales with owner user3 template template0;
revoke connect on database sales from public;

create user emailuser1 password 'emailpass1';
create database email with owner emailuser1 template template0;
revoke connect on database email from public;

create user user4 password 'pass4';
create database rd with owner user4 template template0;
revoke connect on database rd from public;

create user user5 password 'pass5';
create database baking with owner user5 template template0;
revoke connect on database baking from public;


