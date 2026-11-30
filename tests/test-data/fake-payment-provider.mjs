import {createServer} from 'node:http';
import {randomUUID} from 'node:crypto';

// External deterministic provider, isolated from application persistence.
// Control endpoints require the same local-only fixture authentication.
export async function startFakePaymentProvider(port=18089,secret='g6-browser-fixture') {
 const orders=new Map(),refunds=new Map();let nextStatus='PENDING';
 const stats={creates:0,refunds:0};
 const evidence=(order,status)=>({eventId:`${order.attemptId}:${status}`,attemptId:order.attemptId,bookingId:order.bookingId,
  orderReference:order.attemptId,captureReference:status==='SUCCESS'?`capture-${order.attemptId}`:null,
  amount:order.amount,currency:order.currency,environment:'TEST',status,occurredAt:status==='SUCCESS'?order.capturedAt:null});
 const server=createServer(async(req,res)=>{
  try {
   if(req.headers.authorization!==`Bearer ${secret}`){res.writeHead(401).end();return;}
   const chunks=[];for await(const chunk of req)chunks.push(chunk);
   const body=chunks.length?JSON.parse(Buffer.concat(chunks).toString()):null;
   const path=new URL(req.url,'http://127.0.0.1').pathname;let response;
   if(path==='/fixture/next'){nextStatus=body.status;response={ok:true};}
   else if(path==='/fixture/stats')response={...stats,orders:[...orders.values()]};
   else if(path==='/orders'&&req.method==='POST'){
    stats.creates++;let order=orders.get(body.attemptId);
    if(!order){order={...body,status:nextStatus,capturedAt:new Date().toISOString()};orders.set(body.attemptId,order);nextStatus='PENDING';}
    response={orderReference:body.attemptId,redirectUrl:null,qrUrl:null,qrPayload:`FAKE_ONLY_NOT_A_PAYMENT:${body.attemptId}:${body.amount}:${body.currency}`};
   }else if(path.startsWith('/orders/')){
    const id=path.split('/')[2],order=orders.get(id);if(!order){res.writeHead(404).end();return;}
    if(path.endsWith('/outcome')){order.status=body.status;order.capturedAt=new Date().toISOString();}
    if(path.endsWith('/cancel')&&order.status==='PENDING')order.status='CANCELLED';
    response=evidence(order,order.status);
   }else if(path.startsWith('/refunds/')){
    const key=path.split('/')[2];if(req.method==='POST'){
     stats.refunds++;if(!refunds.has(key))refunds.set(key,{status:'SUCCESS',reference:key,occurredAt:new Date().toISOString(),amount:body.amount,currency:body.currency});
    }
    response=refunds.get(key);if(!response){res.writeHead(404).end();return;}
   }else {res.writeHead(404).end();return;}
   res.writeHead(200,{'Content-Type':'application/json'}).end(JSON.stringify(response));
  }catch{res.writeHead(400).end();}
 });
 await new Promise(resolve=>server.listen(port,'127.0.0.1',resolve));
 return {server,stats,orders,close:()=>new Promise(resolve=>server.close(resolve)),secret,run:randomUUID()};
}
