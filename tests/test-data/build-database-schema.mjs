import {readFile,writeFile,copyFile} from 'node:fs/promises';
import {constants} from 'node:fs';

const target='docs/database/current_db.sql';
const baseline='docs/database/current_db.before-alignment.sql';
const names=['V1__movie_ticket_schema.sql','V2__account_suspense_status.sql',
  'V3__versioned_settings_and_counter_sales.sql','V4__refunds_and_admission_rights.sql','V5__reporting_and_retention_evidence.sql',
  'V6__finite_settings_timestamps.sql','V7__email_change_operations.sql','V8__catalog_time_and_archived_screening_guards.sql','V9__showtime_versions_and_unused_inventory.sql','V10__showtime_purchase_serialization.sql','V11__screening_revision_references.sql','V12__payment_dispatch_evidence.sql','V13__original_vnd_system_reversal.sql','V14__check_in_receipt_remaining_admissions.sql','V15__counter_cinema_and_whole_group.sql','V16__customer_refund_dispatch_and_quotes.sql','V17__report_closing_and_captured_basis.sql','V18__online_checkout_concessions.sql','V19__concession_refund_provider_quote.sql','V20__manual_customer_refunds.sql'];
const header=`-- Generated target schema from V1..V20; NOT an observation of the live database.
-- Run ONLY on a new empty application database. Existing V1+V2: apply V3, V4, V5, V6, V7, V8, V9, V10, V11, V12, V13, V14, V15, V16, V17 in order.
-- Existing installed V3-V5 bundle: rehearse and apply V6 then V7 then V8 then V9 then V10 then V11 then V12 then V13 then V14 then V15 then V16 then V17; preserve existing snapshots.
-- V18 through V20 follow V17 for existing databases; rehearse the upgrade before applying it.
-- Original context-only export is preserved in current_db.before-alignment.sql.
-- Source of truth: backend/src/main/resources/db/migration/*.sql.
-- Regenerate: node tests/test-data/build-database-schema.mjs
-- Backend authentication/CSRF/provider verification and external backup/archive workers remain required.
\n`;
const parts=[];
for(const name of names) parts.push(`-- ===== ${name} =====\n`+(await readFile('backend/src/main/resources/db/migration/'+name,'utf8')).replaceAll('\r\n','\n').trimEnd());
const generated=header+parts.join('\n\n')+'\n';
const existing=await readFile(target,'utf8');
if(process.argv.includes('--check')) {
  if(existing.replaceAll('\r\n','\n')!==generated) throw new Error('current_db.sql differs from its migration sources; regenerate it.');
  console.log('PASS consolidated schema matches V1..V20');
} else {
  if(!existing.startsWith('-- Generated target schema')) await copyFile(target,baseline,constants.COPYFILE_EXCL);
  await writeFile(target,generated);
  console.log('Generated '+target+'; original baseline retained.');
}
