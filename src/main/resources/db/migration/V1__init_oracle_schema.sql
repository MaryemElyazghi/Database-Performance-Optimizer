-- ============================================
-- Database Performance Optimizer - Oracle Schema
-- Run this on Oracle to set up the optimizer user and grants
-- ============================================

-- Create application user
CREATE USER dboptimizer IDENTIFIED BY OptPass123
    DEFAULT TABLESPACE USERS
    TEMPORARY TABLESPACE TEMP
    QUOTA UNLIMITED ON USERS;

-- Required privileges
GRANT CREATE SESSION TO dboptimizer;
GRANT CREATE TABLE TO dboptimizer;
GRANT CREATE SEQUENCE TO dboptimizer;
GRANT CREATE PROCEDURE TO dboptimizer;
GRANT CREATE VIEW TO dboptimizer;

-- Required for execution plan capture
GRANT SELECT ON V_$SQL TO dboptimizer;
GRANT SELECT ON V_$SQL_PLAN TO dboptimizer;
GRANT SELECT ON V_$SQL_PLAN_STATISTICS_ALL TO dboptimizer;
GRANT SELECT ON V_$SESSION TO dboptimizer;
GRANT SELECT ON V_$SYSSTAT TO dboptimizer;

-- Required for buffer pool analysis
GRANT SELECT ON V_$BUFFER_POOL_STATISTICS TO dboptimizer;
GRANT SELECT ON V_$SGA TO dboptimizer;
GRANT SELECT ON V_$SGASTAT TO dboptimizer;
GRANT SELECT ON V_$DB_CACHE_ADVICE TO dboptimizer;

-- Required for EXPLAIN PLAN
GRANT SELECT ANY DICTIONARY TO dboptimizer;
GRANT DELETE ON SYS.PLAN_TABLE$ TO dboptimizer;
GRANT INSERT ON SYS.PLAN_TABLE$ TO dboptimizer;
GRANT SELECT ON SYS.PLAN_TABLE$ TO dboptimizer;

-- Required for index analysis
GRANT SELECT ON DBA_INDEXES TO dboptimizer;
GRANT SELECT ON DBA_IND_COLUMNS TO dboptimizer;
GRANT SELECT ON DBA_TAB_STATISTICS TO dboptimizer;
GRANT SELECT ON DBA_TAB_COL_STATISTICS TO dboptimizer;
GRANT SELECT ON DBA_TABLES TO dboptimizer;

-- DBMS_XPLAN access
GRANT EXECUTE ON DBMS_XPLAN TO dboptimizer;

-- Create indexes tablespace
CREATE TABLESPACE INDX
    DATAFILE 'indx01.dbf' SIZE 500M
    AUTOEXTEND ON NEXT 100M MAXSIZE 5G;

COMMIT;
