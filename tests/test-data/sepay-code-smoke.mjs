import {mkdir,writeFile,readFile} from 'node:fs/promises';
import {randomUUID} from 'node:crypto';

try{process.loadEnvFile('.env');}catch(error){if(error.code!=='ENOENT')throw error;}
const output='artifacts/g6-sepay-smoke';
await mkdir(output,{recursive:true});
const required=['PAYMENT_SEPAY_ACCOUNT','PAYMENT_SEPAY_BANK','PAYMENT_SEPAY_TOKEN'];
for(const name of required)if(!process.env[name]||process.env[name]==='...')throw new Error(`${name} is missing`);
const BASE='https://userapi-sandbox.sepay.vn/v2'; // Fixed Test Mode host; never accepts a Live host.
async function request(path,init={}){
 const response=await fetch(BASE+path,{...init,headers:{Authorization:`Bearer ${process.env.PAYMENT_SEPAY_TOKEN}`,'Content-Type':'application/json',...(init.headers||{})},signal:AbortSignal.timeout(20000)});
 let body;try{body=await response.json();}catch{throw new Error(`SePay returned HTTP ${response.status}, non-JSON response`);}
 if(!response.ok)throw new Error(`SePay Sandbox returned HTTP ${response.status}`);
 return body;
}
const accounts=await request('/bank-accounts?per_page=100');
const rows=Array.isArray(accounts.data)?accounts.data:accounts.data?.bank_accounts;
if(!Array.isArray(rows))throw new Error('Unexpected Sandbox account response shape');
const account=rows.find(row=>String(row.account_number)===process.env.PAYMENT_SEPAY_ACCOUNT);
if(!account)throw new Error('Configured account was not found in Sandbox; no transaction created');
if(account.bank_short_name&&String(account.bank_short_name).toUpperCase()!==process.env.PAYMENT_SEPAY_BANK.toUpperCase())throw new Error('Configured bank does not match Sandbox account; no transaction created');
const evidence={environment:'TEST',sandboxHost:BASE,accountMatched:true,bank:process.env.PAYMENT_SEPAY_BANK,
 accountFieldNames:Object.keys(account),checkedAt:new Date().toISOString()};
await writeFile(`${output}/preflight.json`,JSON.stringify(evidence,null,2));
console.log(JSON.stringify(evidence));
if(process.argv.includes('--simulate')){
 let intent;
 try{intent=JSON.parse(await readFile(`${output}/intent.json`,'utf8'));}
 catch(error){
  if(error.code!=='ENOENT')throw error;
  const sample=JSON.parse(await readFile(`${output}/code-sample.json`,'utf8'));
  if(!/^MT[0-9A-Z]{25}$/.test(sample.code))throw new Error('Java-generated code sample is invalid');
  intent={attemptId:sample.attemptId,code:sample.code,amount:10000,key:randomUUID(),accountId:account.id,createdAt:new Date().toISOString()};
  await writeFile(`${output}/intent.json`,JSON.stringify(intent,null,2),{flag:'wx'});
 }
 if(intent.accountId!==account.id)throw new Error('Existing smoke intent belongs to a different test account');
 let created;
 try{created=JSON.parse(await readFile(`${output}/created.json`,'utf8'));}
 catch(error){
  if(error.code!=='ENOENT')throw error;
  // Do not pass code: this test must exercise content extraction, not inject a pre-recognized code.
  const result=await request('/transactions/simulate',{method:'POST',headers:{'Idempotency-Key':intent.key},body:JSON.stringify({
   type:'payment_in',amount:intent.amount,bank_account_xid:account.id,overrides:{content:`Thanh toan ve ${intent.code}`},
  })});
  created={transactionId:result.data?.xid||result.data?.id||result.xid,warningCount:result.data?.warnings?.length||0};
  await writeFile(`${output}/created.json`,JSON.stringify(created,null,2));
 }
 if(!created.transactionId)throw new Error('Simulation response did not return a transaction ID; inspect provider before retrying');
 const detail=await request('/transactions/'+encodeURIComponent(created.transactionId));
 const transaction=detail.data;
 const result={environment:'TEST',transactionId:created.transactionId,amount:intent.amount,expectedCode:intent.code,
  recognizedCode:transaction?.code,content:transaction?.transaction_content,codeLength:intent.code.length,suffixLength:intent.code.length-2,
  passed:transaction?.code===intent.code&&String(transaction.account_number)===process.env.PAYMENT_SEPAY_ACCOUNT&&Number(transaction.amount_in)===intent.amount,
  checkedAt:new Date().toISOString()};
 await writeFile(`${output}/result.json`,JSON.stringify(result,null,2));console.log(JSON.stringify(result));
 if(!result.passed)throw new Error('SePay did not recognize the exact MT + 25 code');
}
