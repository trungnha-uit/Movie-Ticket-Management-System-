import {mkdir, readFile, writeFile} from 'node:fs/promises';
import assert from 'node:assert/strict';

// Source of the G0 design artifact, not a runtime controller generator.
const ref = name => ({$ref: `#/components/schemas/${name}`});
const str = {type: 'string'};
const uuid = {type: 'string', format: 'uuid'};
const instant = {type: 'string', format: 'date-time'};
const date = {type: 'string', format: 'date'};
const integer = {type: 'integer', format: 'int32', minimum: 0};
const positive = {...integer, minimum: 1, maximum: 2147483647};
const settingsVersion = {type:'integer',format:'int64',minimum:1,description:'Database bigint version; distinct from int32 setting values. Clients reject versions they cannot represent exactly.'};
const money = {type: 'string', pattern: '^-?[0-9]+(\\.[0-9]{1,2})?$', description: 'Exact decimal; VND original purchase/report value. No floating point repricing.'};
const ids = {type: 'array', minItems: 1, uniqueItems: true, items: uuid};
const text = {type: 'string', minLength: 1};
const object = (properties, required = Object.keys(properties)) => ({type: 'object', additionalProperties: false, ...(required.length ? {required} : {}), properties});
const list = name => object({items: {type: 'array', items: ref(name)}, nextCursor: {type: 'string', nullable: true}, observedAt: instant});
const schemas = {
  Error: object({code: str, message: str, requestId: uuid, fieldErrors: {type: 'array', items: object({field: str, code: str})}}, ['code', 'message', 'requestId']),
  SettingsInput: object({expectedVersion: settingsVersion, maxSeats: positive, holdMinutes: positive, bufferMinutes: positive, refundMinutes: positive}),
  Settings: object({version: settingsVersion, maxSeats: positive, holdMinutes: positive, bufferMinutes: positive, refundMinutes: positive, changedAt: instant, changedBy: {...uuid,nullable:true}}),
  SelectionPolicy: object({version:settingsVersion,maxSeats:positive}),
  EmailChangeInput: object({newEmail:{type:'string',format:'email',maxLength:254}}),
  EmailChangeChallenge: object({challengeId:uuid,targetEmail:{type:'string',format:'email'},expiresAt:instant,resendAvailableAt:instant,remainingAttempts:{...integer,maximum:5}}),
  EmailChangeConfirm: object({challengeId:uuid,code:{type:'string',pattern:'^[0-9]{6}$'}}),
  EmailChangeResend: object({challengeId:uuid}),
  EmailChanged: object({customerId:uuid,email:{type:'string',format:'email'},changedAt:instant}),
  MovieInput: object({title:{...text,maxLength:200},slug:{...text,maxLength:200,pattern:'^[a-z0-9]+(?:-[a-z0-9]+)*$'},description:{...text,maxLength:10000},durationMinutes:positive,
    posterUrl:{type:'string',format:'uri',maxLength:2048,description:'Absolute HTTP(S) URL without credentials.'},ageRating:{...text,maxLength:20},
    releaseDate:{...date,nullable:true},genres:{type:'array',minItems:1,maxItems:10,items:{...text,maxLength:80}}},['title','slug','description','durationMinutes','posterUrl','ageRating','genres']),
  Movie: object({id:uuid,title:str,slug:str,description:str,durationMinutes:positive,posterUrl:str,ageRating:str,releaseDate:{...date,nullable:true},status:{type:'string',enum:['ACTIVE','ARCHIVED']},createdAt:instant,genres:{type:'array',items:str}}),
  MovieUpdate: ref('MovieInput'),
  VersionInput: object({expectedVersion: positive}),
  Genre:object({name:str,slug:str}),
  LocationInput: object({name:{...text,maxLength:200},code:{...text,maxLength:80}}),
  Location: object({id:uuid,name:str,code:str}),
  CinemaInput: object({locationId:uuid,name:{...text,maxLength:200},address:{...text,maxLength:1000},opensBeforeMinutes:{...integer,maximum:2147483647},closesAfterMinutes:{...integer,maximum:2147483647}}),
  Cinema: object({id:uuid,locationId:uuid,name:str,address:str,opensBeforeMinutes:integer,closesAfterMinutes:integer}),
  CinemaUpdate: ref('CinemaInput'),
  HallInput: object({cinemaId:uuid, name:text, layoutId:uuid}),
  Hall: object({id:uuid,cinemaId:uuid,name:str,layoutId:uuid,layoutLockedAt:{...instant,nullable:true},seatCount:integer}),
  HallName:object({cinemaId:uuid,name:{...text,maxLength:200}}),
  LayoutAssignment: object({cinemaId:uuid,layoutId:uuid}),
  Layout: object({id:uuid,name:str,positions:{type:'array',items:object({seatCode:str,rowLabel:str,columnNumber:positive,x:{type:'number',minimum:0},y:{type:'number',minimum:0}})}}),
  ShowtimeInput: object({movieId:uuid,locationId:uuid,cinemaId:uuid,hallId:uuid,startsAt:instant,basePrice:money,status:{type:'string',enum:['DRAFT','PUBLISHED']}}),
  Showtime: object({id:uuid,movieId:uuid,movieTitle:str,locationId:uuid,locationName:str,cinemaId:uuid,cinemaName:str,hallId:uuid,hallName:str,startsAt:instant,endsAt:instant,bufferEndsAt:instant,status:{type:'string',enum:['DRAFT','PUBLISHED','REMOVED']},basePrice:money,currency:{type:'string',enum:['VND']},capturedBufferMinutes:positive,settingsVersion,version:settingsVersion}),
  ShowtimeVersionInput:object({expectedVersion:settingsVersion}),
  ScreeningAvailability:object({total:integer,available:integer,held:integer,booked:integer,status:{type:'string',enum:['AVAILABLE','SOLD_OUT','TEMPORARILY_UNAVAILABLE']}}),
  PublicScreening:object({id:uuid,movieId:uuid,movieTitle:str,locationId:uuid,locationName:str,cinemaId:uuid,cinemaName:str,hallId:uuid,hallName:str,startsAt:instant,endsAt:instant,basePrice:money,currency:{type:'string',enum:['VND']},availability:ref('ScreeningAvailability')}),
  PublicScreeningDetail:object({screening:ref('PublicScreening'),serverTime:instant}),
  Availability: object({showtimeId:uuid, observedAt:instant, maxSeats:positive, settingsVersion:positive, soldOut:{type:'boolean'}, seats:{type:'array',items:object({id:uuid,code:str,x:integer,y:integer,state:{type:'string',enum:['AVAILABLE','HELD','BOOKED']},price:money,heldByMe:{type:'boolean'}})}}),
  HoldInput: object({showtimeId:uuid,seatIds:ids}),
  HeldBooking: object({id:uuid,showtimeId:uuid,status:{type:'string',enum:['HELD','CONFIRMED','EXPIRED','CANCELLED','REVERSAL_PENDING','REVERSED']},seatIds:ids,total:money,currency:{type:'string',enum:['VND']},deadline:instant,settingsVersion,maxSeats:positive,holdMinutes:positive,refundMinutes:positive}),
  HoldResult:object({hold:ref('HeldBooking'),serverTime:instant}),
  CheckoutSummary:object({movieId:uuid,movieTitle:str,cinema:str,hall:str,startsAt:instant,seatLabels:{type:'array',items:str}}),
  CheckoutResult:object({hold:ref('HeldBooking'),serverTime:instant,summary:ref('CheckoutSummary')}),
  SeatMap:object({customerId:uuid,screening:ref('PublicScreening'),seats:{type:'array',items:object({id:uuid,code:str,row:str,column:positive,state:{type:'string',enum:['AVAILABLE','HELD','BOOKED','SELECTED']}})},holds:{type:'array',items:ref('HeldBooking')},maxSeats:positive,serverTime:instant}),
  Buyer: object({name:text,contact:text}),
  CounterInput: object({showtimeId:uuid,seatIds:ids,buyer:ref('Buyer'),method:{type:'string',enum:['CASH','BANK_TRANSFER']}}),
  StaffPurchaseStatus: object({bookingId:uuid,bookingStatus:str,collectionRecorded:{type:'boolean'},ticketIssued:{type:'boolean'}}),
  Booking: object({id:uuid,showtimeId:uuid,channel:{type:'string',enum:['ONLINE','COUNTER']},status:{type:'string',enum:['HELD','CONFIRMED','EXPIRED','CANCELLED','REVERSAL_PENDING','REVERSED']},seatIds:ids,totalAmount:money,currency:{type:'string',enum:['VND']},holdStartedAt:instant,holdExpiresAt:instant,settingsVersion:positive,capturedMaxSeats:positive,capturedHoldMinutes:positive,capturedRefundMinutes:positive,observedAt:instant}),
  AttemptInput: object({method:{type:'string',enum:['BANK_TRANSFER','CARD','FAKE']}}),
  AttemptCheckout:object({orderReference:str,redirectUrl:{type:'string',nullable:true},qrUrl:{type:'string',nullable:true},qrPayload:{type:'string',nullable:true}}),
  PaymentMethods:object({methods:{type:'array',items:{type:'string',enum:['BANK_TRANSFER','CARD','FAKE']}}}),
  Attempt: object({id:uuid,bookingId:uuid,key:uuid,method:{type:'string',enum:['BANK_TRANSFER','CARD','FAKE']},status:{type:'string',enum:['CREATED','PENDING','UNKNOWN','SUCCESS','FAILED','CANCELLED']},active:{type:'boolean'},provider:{type:'string',enum:['SEPAY','PAYPAL','FAKE']},environment:{type:'string',enum:['SANDBOX','TEST']},amount:{type:'number'},currency:str,providerAmount:{type:'number'},providerCurrency:str,rate:{type:'number'},rateSource:{type:'string',nullable:true},quotedAt:{...instant,nullable:true},orderReference:{type:'string',nullable:true},captureReference:{type:'string',nullable:true},createdAt:instant,dispatchStartedAt:{...instant,nullable:true},checkout:{...ref('AttemptCheckout'),nullable:true}}),
  LatestAttempt:object({attempt:{...ref('Attempt'),nullable:true}}),
  Receipt: object({id:uuid,bookingId:uuid,staffId:uuid,amount:money,currency:{type:'string',enum:['VND']},collectedAt:instant,ticketId:uuid}),
  AssignmentInput: object({cinemaId:uuid,expectedVersion:{type:"integer",format:"int64",minimum:0}}),
  Assignment: object({staffId:uuid,cinemaId:{...uuid,nullable:true},
    version:{type:'integer',format:'int64',minimum:0},changedAt:{...instant,nullable:true}}),
  CounterSale: object({hold:ref('HeldBooking'),buyer:object({name:text,contact:{...str,nullable:true},method:{type:'string',enum:['CASH','BANK_TRANSFER']}}),serverTime:instant}),
  CounterSalesPage: object({items:{type:'array',items:ref('CounterSale')},hasMore:{type:'boolean'}}),
  CounterSeats: object({showtimeId:uuid,seats:{type:'array',items:object({id:uuid,code:str,row:str,column:positive,state:str})},
    maxSeats:positive,price:money,currency:str,bankTransferAvailable:{type:'boolean'}}),
  CounterTicket: object({id:uuid,bookingId:uuid,buyerName:str,details:{type:'object',additionalProperties:true},
    admittedCount:integer,qrToken:{...str,nullable:true}}),
  CounterCashReceipt: object({id:uuid,bookingId:uuid,staffId:uuid,requestId:uuid,amount:{type:'number'},currency:str,collectedAt:instant}),
  RefundInput: object({seatIds:ids,reason:text}),
  DecisionInput: object({decision:{type:'string',enum:['APPROVE','REJECT']},reason:text,expectedVersion:settingsVersion}),
  Refund: object({id:uuid,bookingId:uuid,customerId:uuid,seatIds:ids,reason:str,amount:{type:'number'},currency:str,
    status:{type:'string',enum:['PENDING_REVIEW','APPROVED','PROCESSING','UNCERTAIN','COMPLETED','REJECTED','CLOSED_FAILED']},
    version:settingsVersion,requestedAt:instant,decidedBy:{...uuid,nullable:true},decidedAt:{...instant,nullable:true},
    decisionReason:{...str,nullable:true},completedAt:{...instant,nullable:true}}),
  RefundOptions: object({cutoff:instant,serverTime:instant,eligible:{type:'boolean'},
    seats:{type:'array',items:object({id:uuid,label:str,amount:{type:'number'}})}}),
  Rights: object({purchased:integer,admitted:integer,refunded:integer,blocked:integer,remaining:integer,status:{type:'string',enum:['VALID','PARTIALLY_USED','USED','AWAITING_REFUND','REFUNDED','EXPIRED']}}),
  Ticket: object({id:uuid,bookingId:uuid,movieTitle:str,cinemaName:str,showtimeStartsAt:instant,seatLabels:{type:'array',items:str},buyerName:str,totalAmount:money,currency:str,qrToken:{type:'string',writeOnly:false,description:'Sensitive authenticated response only; never log/cache.'},rights:ref('Rights'),observedAt:instant}),
  MyTickets: object({serverTime:instant,tickets:{type:'array',items:object({id:uuid,bookingId:uuid,customerName:str,
    details:{type:'object',additionalProperties:true},startsAt:instant,checkInOpensAt:instant,checkInClosesAt:instant,
    seatCount:integer,admittedCount:integer,refundedCount:integer,blockedCount:integer,remainingAdmissions:integer,
    status:{type:'string',enum:['VALID','PARTIALLY_USED','USED','AWAITING_REFUND','REFUNDED','EXPIRED']},qrToken:{...str,nullable:true}})}}),
  StaffDashboard: object({cinema:{...str,nullable:true},serverTime:instant,showtimes:{type:'array',items:
    object({id:uuid,movie:str,hall:str,startsAt:instant,opensAt:instant,closesAt:instant})}}),
  PreviewInput: object({qrToken:{...text,maxLength:512},showtimeId:uuid}),
  CheckInInput: object({qrToken:{...text,maxLength:512},showtimeId:uuid,count:positive}),
  Preview: object({ticketId:{...uuid,nullable:true},showtimeId:uuid,result:{type:'string',enum:['VALID','PARTIALLY_USED',
    'INVALID_QR','FULLY_USED','WRONG_SHOWTIME','INVALID_SHOWTIME','CHECK_IN_TOO_EARLY','CHECK_IN_TOO_LATE','AWAITING_REFUND','REFUNDED']},
    rights:{...object({purchasedCount:integer,admittedCount:integer,refundedCount:integer,blockedCount:integer,
      remainingAdmissions:integer,status:str}),nullable:true},opensAt:instant,closesAt:instant,observedAt:instant}),
  CheckIn: object({requestId:uuid,ticketId:{...uuid,nullable:true},result:{type:'string',enum:[
    'ACCEPTED','INVALID_QR','FULLY_USED','WRONG_SHOWTIME','INVALID_COUNT','EXCEEDS_REMAINING',
    'INVALID_SHOWTIME','CHECK_IN_TOO_EARLY','CHECK_IN_TOO_LATE','AWAITING_REFUND','REFUNDED']},
    admittedCount:integer,remainingAdmissions:{...integer,nullable:true},processedAt:instant}),
  Input: object({cinemaId:uuid,month:{type:'string',pattern:'^[0-9]{4}-(0[1-9]|1[0-2])$'},component:{type:'string',enum:['B','D','E','G1','G2','G3','G4']},amount:money,sourceReference:text,occurredOn:date,expectedVersion:integer}),
  InputRecord: object({id:uuid,input:ref('Input'),version:positive,recordedBy:uuid,recordedAt:instant}),
  CloseInput: object({cinemaId:uuid,month:{type:'string',pattern:'^[0-9]{4}-(0[1-9]|1[0-2])$'},expectedVersion:positive}),
  Report: object({id:uuid,kind:{type:'string',enum:['BM22','BM23']},version:positive,state:{type:'string',enum:['DRAFT','CLOSED']},cutoff:instant,from:date,to:date,cinemaId:{...uuid,nullable:true},method:{type:'string',enum:['CASH','BANK_TRANSFER','CARD','ALL']},complete:{type:'boolean'},missingInputs:{type:'array',items:str},unresolvedOperations:{type:'array',items:uuid},sourceIds:{type:'array',items:uuid},totals:object({gross:money,refunds:money,net:money,paidBookingCount:integer,average:money,A:money,B:money,C:money,D:money,E:money,F:money,G:money,I:money},[]),adjustments:{type:'array',items:object({sourceId:uuid,originalOn:date,effectiveOn:date,amount:money,reason:str})}}),
  ArchiveIndex: object({bookingId:uuid,state:{type:'string',enum:['PRIMARY','COPIED','VERIFIED','ARCHIVED']}}),
  ArchiveRequest: object({id:uuid,bookingId:uuid,requestedAt:instant,dueAt:instant,fulfilledAt:{...instant,nullable:true}}),
};
for(const name of ['Movie','Location','Cinema','Hall','Layout','Showtime','Booking','Ticket','InputRecord']) schemas[`${name}Page`]=list(name);
schemas.MoviePage=object({items:{type:'array',items:ref('Movie')},total:{type:'integer',format:'int64',minimum:0},page:integer,size:{...positive,maximum:100}});
schemas.ShowtimePage=object({items:{type:'array',items:ref('Showtime')},total:{type:'integer',format:'int64',minimum:0},page:integer,size:{...positive,maximum:100}});
schemas.PublicScreeningPage=object({items:{type:'array',items:ref('PublicScreening')},total:{type:'integer',format:'int64',minimum:0},page:integer,size:{...positive,maximum:100},serverTime:instant});
schemas.ShowtimeUpdate=object({...schemas.ShowtimeInput.properties,status:{type:'string',enum:['DRAFT','PUBLISHED','REMOVED']},expectedVersion:settingsVersion});
for(const [name,singular] of [['Locations','Location'],['Cinemas','Cinema'],['Halls','Hall'],['Layouts','Layout'],['Genres','Genre']])schemas[name]={type:'array',items:ref(singular)};
schemas.VenueSnapshot=object({locations:ref('Locations'),cinemas:ref('Cinemas'),halls:ref('Halls'),layouts:ref('Layouts')});

const parameters={
  RequestId:{name:'X-Request-ID',in:'header',required:false,schema:uuid,description:'Correlation only. Server generates UUID if omitted; not a business idempotency key.'},
  Idempotency:{name:'Idempotency-Key',in:'header',required:true,schema:uuid,description:'Persist with authenticated actor, operation/resource and canonical payload. Identical replay returns original; changed payload 409. Check replay before fresh cutoff/window eligibility, after current authorization.'},
  Cursor:{name:'cursor',in:'query',required:false,schema:str,description:'Opaque stable (sort key, UUID, filter/scope) cursor. Invalid/changed scope is 400; newest createdAt/id first unless documented otherwise.'},
  Limit:{name:'limit',in:'query',required:false,schema:{...positive,maximum:100,default:20}},
};
const pRef=name=>({$ref:`#/components/parameters/${name}`});
const query=(name,schema,required=false)=>({name,in:'query',required,schema});
const errorCodes={400:['VALIDATION_ERROR','INVALID_CURSOR','TIME_OVERFLOW','CHALLENGE_INVALID','CHALLENGE_EXPIRED'],401:['AUTHENTICATION_REQUIRED','INVALID_PROVIDER_AUTH'],403:['FORBIDDEN','CSRF_INVALID','CINEMA_SCOPE_DENIED'],404:['NOT_FOUND'],409:['VERSION_CONFLICT','IDEMPOTENCY_CONFLICT','SEAT_UNAVAILABLE','ACTIVE_ATTEMPT_EXISTS','HOLD_EXPIRED','SCHEDULE_CONFLICT','LAYOUT_LOCKED','REFUND_INELIGIBLE','REFUND_BUDGET_EXCEEDED','CHECKIN_REJECTED','REPORT_INCOMPLETE','REPORT_CLOSED','UNRESOLVED_PAYMENT','EMAIL_UNAVAILABLE_OR_IN_USE'],429:['RATE_LIMITED','CHALLENGE_ATTEMPTS_EXHAUSTED','RESEND_COOLDOWN'],503:['PROVIDER_UNAVAILABLE','EMAIL_UNAVAILABLE']};
errorCodes[400].push('INVALID_MOVIE','INVALID_CATALOG_QUERY','INVALID_VENUE','INVALID_SHOWTIME','INVALID_SHOWTIME_QUERY');
errorCodes[401].push('UNAUTHENTICATED');errorCodes[403].push('ACCESS_DENIED');
errorCodes[404].push('MOVIE_NOT_FOUND','VENUE_NOT_FOUND','SHOWTIME_NOT_FOUND');errorCodes[409].push('MOVIE_CONFLICT','VENUE_CONFLICT','SHOWTIME_CONFLICT');
const response=(schema,description='Success')=>({description,headers:{'X-Request-ID':{schema:uuid},'Cache-Control':{schema:{type:'string',example:'no-store'}}},...(schema?{content:{'application/json':{schema:ref(schema)}}}:{})});
const sharedResponses=Object.fromEntries(Object.entries(errorCodes).map(([code,codes])=>[`Error${code}`,{
 ...response('Error',codes.join(', ')), 'x-error-codes':codes,
 ...(code==='429'?{headers:{...response().headers,'Retry-After':{schema:positive,description:'Seconds before retry; not permission to repeat an uncertain money operation.'}}}:{})
}]));
const trace={
 BookingSettings:{srs:['ID-22'],cases:['CFG-01–16','SRH-01–09','SRH-17–18']},
 Identity:{srs:['ID-05'],cases:['IAR-01–12','ECH-01–12']},
 Catalog:{srs:['ID-06','ID-07'],cases:['CAT-A01–12','G3-01-07/10/13-15']},
 VenueContext:{srs:['ID-08','ID-09'],cases:['CTR-03/05','G3-08-12; NFR-08']},
 ShowtimeContext:{srs:['ID-10','ID-11'],cases:['CFG-11–15','G4-01–09']},
 BookingPurchases:{srs:['ID-12','ID-13','ID-14'],cases:['CFG-05–10/14','CTR-06','BTR-01–20 for archive retrieval']},
 PaymentOperations:{srs:['ID-15','ID-16'],cases:['G6-01-14; provider smoke scopes recorded separately']},
 TicketRights:{srs:['ID-17','ID-18'],cases:['ACC-01–14','SRH-11–14','RAD-01–16']},
 StaffAssignments:{srs:['ID-20'],cases:['CTR-02/03/12/16']},
 CounterSales:{srs:['ID-20','ID-17'],cases:['CTR-01–16']},
 TicketValidation:{srs:['ID-19'],cases:['VAL; see ticket-validation.md','RAD-01–16','CTR-13–15']},
 CustomerRefunds:{srs:['ID-21'],cases:['REF-01–12','RSL-01–12','RAD-01–16','SRH-06–10']},
 BookingReports:{srs:['ID-23'],cases:['RPS-01–12','REP-01–20']},
};
const paths={};
function operation(path,method,id,owner,role,input,output,description,{page=false,queryParams=[],key=false,gate=null,revision=false,status=200}={}) {
  const auth=role==='PUBLIC'?[]:role==='PROVIDER'?[{providerAuthentication:[]}]:[{sessionCookie:[],...(method==='get'?{}:{csrfToken:[]})}];
  const params=[pRef('RequestId'),...Array.from(path.matchAll(/\{(\w+)\}/g),m=>({name:m[1],in:'path',required:true,schema:m[1]==='provider'?{type:'string',enum:['sepay','paypal','fake']}:uuid})),...(page?[pRef('Cursor'),pRef('Limit')]:[]),...queryParams,...(key?[pRef('Idempotency')]:[])];
  const responses={[status]:response(output)};
  for(const code of Object.keys(errorCodes)) responses[code]={$ref:`#/components/responses/Error${code}`};
  (paths[path]??={})[method]={operationId:id,tags:[owner],summary:id,description,security:auth,parameters:params,
    ...(input?{requestBody:{required:true,content:{'application/json':{schema:ref(input)}}}}:{}),responses,
    'x-owner':owner,'x-srs-ids':[...trace[owner].srs,...(role==='PUBLIC'||role==='PROVIDER'?[]:['ID-04'])],
    'x-acceptance-cases':trace[owner].cases,'x-role':role,'x-implementation-status':revision?'target-revision':'not-implemented',
    'x-policy-gate':gate,'x-clock':'Server/database authoritative time after locks; injectable clock in isolated tests only.'};
}
const op=operation;
op('/api/v1/admin/settings','get','readSettings','BookingSettings','ADMIN',null,'Settings','Current system-wide version; Cinema windows are separate.');
op('/api/v1/admin/settings','put','changeSettings','BookingSettings','ADMIN','SettingsInput','Settings','Atomic expected-version update. Technical int32 range, no business ceiling. Existing snapshots/deadlines never change.');
op('/api/v1/booking/settings','get','readSelectionPolicy','BookingSettings','PUBLIC',null,'SelectionPolicy','Public selection guidance without Admin audit identity. Not an acquired hold or a captured Booking policy.');
for (const path of ['/api/v1/admin/settings','/api/v1/booking/settings']) {
  for (const entry of Object.values(paths[path])) entry['x-implementation-status']='implemented-g1';
}
op('/api/v1/identity/email-change','post','requestEmailChange','Identity','CUSTOMER','EmailChangeInput','EmailChangeChallenge','Active verified Customer only. Six-digit code to unique new target email, hashed purpose/principal/target-bound evidence, 10-minute lifetime and maximum five wrong attempts. Current verified email stays active until commit. Mail failure cannot claim sent or invalidate an earlier usable challenge.',{key:true,status:201});
op('/api/v1/identity/email-change/confirm','post','confirmEmailChange','Identity','CUSTOMER','EmailChangeConfirm','EmailChanged','One-time code, server expiry and attempts; atomically recheck target uniqueness and replace email. Preserve Customer/provider/Booking/Ticket IDs, refresh current session, revoke other sessions and all old reset tokens. No automatic provider-email relinking.',{key:true});
op('/api/v1/identity/email-change/resend','post','resendEmailChange','Identity','CUSTOMER','EmailChangeResend','EmailChangeChallenge','Resend after 60 seconds; new six-digit code and 10-minute expiry, up to five wrong attempts; supersede old code only after successful dispatch. Purpose-bound to same principal/new email; no registration/reset challenge substitution.',{key:true});
for (const path of ['/api/v1/identity/email-change','/api/v1/identity/email-change/confirm','/api/v1/identity/email-change/resend']) {
  paths[path].post['x-implementation-status']='implemented-g2';
}

const moviePages=[query('page',{...integer,default:0}),query('size',{...positive,maximum:100,default:20})];
op('/api/v1/movies','get','findMovies','Catalog','PUBLIC',null,'MoviePage','Active catalog; Location membership derives from non-removed Showtimes through Venue/Scheduling contracts.',{queryParams:[...moviePages,query('search',{...str,maxLength:200}),query('locationId',uuid),query('genre',{...str,maxLength:80})]});
op('/api/v1/movies/{movieId}','get','movieDetails','Catalog','PUBLIC',null,'Movie','ACTIVE Movie details by UUID or slug; missing/archived 404. Historical purchases use authenticated snapshot contracts.');
paths['/api/v1/movies/{movieId}'].get.parameters.find(p=>p.name==='movieId').schema={type:'string',maxLength:200,description:'Movie UUID or slug'};
op('/api/v1/genres','get','catalogGenres','Catalog','PUBLIC',null,'Genres','Genres linked to ACTIVE Movies.');
op('/api/v1/admin/movies','get','adminMovieList','Catalog','ADMIN',null,'MoviePage','All states, newest first; literal title/slug search.',{queryParams:[query('page',{...integer,default:0}),query('size',{...positive,maximum:100,default:25}),query('q',{...str,maxLength:200})]});
op('/api/v1/admin/movies','post','createMovie','Catalog','ADMIN','MovieInput','Movie','Validated complete metadata and genres, atomic creation.',{status:201});
op('/api/v1/admin/movies/{movieId}','put','editMovie','Catalog','ADMIN','MovieInput','Movie','Complete validated metadata; preserve snapshots. Future duration conflicts roll back the whole change.');
op('/api/v1/admin/movies/{movieId}/archive','post','archiveMovie','Catalog','ADMIN',null,'Movie','Naturally idempotent archive; reject future non-removed Showtimes, retain historical purchase references.');
for(const [name,singular,input,output] of [['locations','Location','LocationInput','Locations'],['cinemas','Cinema','CinemaInput','Cinemas']]) {
 op(`/api/v1/${name}`,'get',`list${singular}s`,'VenueContext','PUBLIC',null,output,'Configured venue hierarchy arrays.',{queryParams:name==='cinemas'?[query('locationId',uuid)]:[]});
 op(`/api/v1/admin/${name}`,'post',`create${singular}`,'VenueContext','ADMIN',input,singular,'Manage configured project venues; no dynamic Hall assignment.',{status:201});
}
op('/api/v1/admin/locations/{locationId}','put','editLocation','VenueContext','ADMIN','LocationInput','Location','Edit configured name/code, preserving identity.');
op('/api/v1/admin/cinemas/{cinemaId}','put','editCinema','VenueContext','ADMIN','CinemaInput','Cinema','Required nonnegative int32 offsets, no global defaults; preserve Location identity.');
op('/api/v1/cinemas/{cinemaId}/halls','get','listHalls','VenueContext','PUBLIC',null,'Halls','Configured physical halls, assigned layouts and seat counts.');
op('/api/v1/admin/venues','get','adminVenues','VenueContext','ADMIN',null,'VenueSnapshot','Consistent configured hierarchy and predefined layout snapshot.');
op('/api/v1/admin/halls','post','createHall','VenueContext','ADMIN','HallInput','Hall','Assign existing predefined template and materialize exactly its physical seats in one transaction.',{status:201});
op('/api/v1/admin/halls/{hallId}','put','renameHall','VenueContext','ADMIN','HallName','Hall','Rename without changing Cinema or physical seat meaning.');
op('/api/v1/admin/layouts','get','listLayouts','VenueContext','ADMIN',null,'Layouts','Predefined templates with positions; no dynamic layout creation.');
op('/api/v1/admin/halls/{hallId}/layout','put','assignHallLayout','VenueContext','ADMIN','LayoutAssignment','Hall','Reject changes forever after any Showtime use, including draft/removed/deleted; identical layout is a no-op.');
for(const item of Object.values(paths))for(const entry of Object.values(item))if(['Catalog','VenueContext'].includes(entry['x-owner']))entry['x-implementation-status']='implemented-g3';
op('/api/v1/showtimes','get','movieShowtimes','ShowtimeContext','PUBLIC',null,'PublicScreeningPage','Upcoming PUBLISHED active-Movie screenings. Vietnam half-open day; default today. Sold Out remains visible only when every physical seat is BOOKED; held allocations stay temporary until Booking releases them. Read-only consistent snapshot, no buyer data.',{queryParams:[...moviePages,query('movieId',uuid,true),query('locationId',uuid),query('cinemaId',uuid),query('on',date)]});
op('/api/v1/showtimes/{showtimeId}','get','publicShowtime','ShowtimeContext','PUBLIC',null,'PublicScreeningDetail','Re-read real screening ID and Booking-owned availability; no hold is created. Missing, draft, removed, started or archived-Movie screening returns 404.');
op('/api/v1/admin/showtimes','get','manageShowtimes','ShowtimeContext','ADMIN',null,'ShowtimePage','Admin schedule including drafts/removed.',{queryParams:[...moviePages,query('movieId',uuid),query('locationId',uuid),query('cinemaId',uuid),query('on',date)]});
op('/api/v1/admin/showtimes','post','createShowtime','ShowtimeContext','ADMIN','ShowtimeInput','Showtime','Capture buffer/version, validate archived Movie, hierarchy, preceding captured buffer and overlap; materialize all physical seats.',{status:201});
op('/api/v1/admin/showtimes/{showtimeId}','put','editShowtime','ShowtimeContext','ADMIN','ShowtimeUpdate','Showtime','Retain captured buffer; reject prohibited HELD/PENDING/confirmed changes and overlap.');
op('/api/v1/admin/showtimes/{showtimeId}/remove','post','removeShowtime','ShowtimeContext','ADMIN','ShowtimeVersionInput','Showtime','Naturally idempotent logical removal; reject confirmed/live HELD/unresolved payment guards. Never unlock Hall layout.');
for(const item of Object.values(paths))for(const entry of Object.values(item))if(entry['x-owner']==='ShowtimeContext')entry['x-implementation-status']='implemented-g4';
op('/api/v1/showtimes/{showtimeId}/seats','get','seatAvailability','BookingPurchases','CUSTOMER',null,'SeatMap','Real physical inventory, only principal-owned live holds restored as SELECTED. No disclosure of other owners; observation does not acquire seats.');
op('/api/v1/bookings/holds','post','createHold','BookingPurchases','CUSTOMER','HoldInput','HoldResult','Verified active Customer; server priced atomic all-seat hold with coherent settings/version/deadline. Identical request replays the same Booking before fresh eligibility; changed selection conflicts.',{key:true});
op('/api/v1/bookings/{bookingId}','get','ownedBooking','BookingPurchases','CUSTOMER',null,'CheckoutResult','Principal-owned Booking with captured screening and assigned-seat display details; snapshots/deadline retained on reload, inaccessible owner returns 404.');
op('/api/v1/bookings/{bookingId}/end','post','releaseHold','BookingPurchases','CUSTOMER',null,'HoldResult','Naturally idempotent by owned Booking ID. Unpaid hold termination, CSRF required. CREATED/PENDING/UNKNOWN/SUCCESS prevents release; G6 provider reconciliation remains required. Cannot cancel a confirmed purchase.');
for(const path of ['/api/v1/showtimes/{showtimeId}/seats','/api/v1/bookings/holds','/api/v1/bookings/{bookingId}','/api/v1/bookings/{bookingId}/end'])for(const entry of Object.values(paths[path]))entry['x-implementation-status']='implemented-g5';
op('/api/v1/payment-methods','get','paymentMethods','PaymentOperations','CUSTOMER',null,'PaymentMethods','Server-enabled methods only. FAKE is unavailable in prod; no client provider/environment or conversion input.');
op('/api/v1/bookings/{bookingId}/payment-attempts','post','startPaymentAttempt','PaymentOperations','CUSTOMER','AttemptInput','Attempt','Verified Customer owns online Booking. One active attempt. Backend chooses provider/environment and immutable quote; no client amount/rate. Same key replays same Attempt, new retry only after failure within original hold. Counter authorization remains G8.',{key:true});
op('/api/v1/bookings/{bookingId}/payment-attempts/latest','get','paymentStatus','PaymentOperations','CUSTOMER',null,'LatestAttempt','Owned latest Attempt, null when none exists. No provider I/O; browser return never establishes SUCCESS.');
op('/api/v1/bookings/{bookingId}/payment-attempts/refresh','post','refreshPaymentStatus','PaymentOperations','CUSTOMER',null,'LatestAttempt','Owned CSRF-protected query/reconciliation. Provider I/O outside transaction; verified outcomes apply atomically to the original purchase.');
op('/api/v1/payments/webhooks/{provider}','post','providerWebhook','PaymentOperations','PROVIDER',null,null,'Fake/SePay configured Authorization authentication; PayPal Sandbox transmission verification. Authenticated hints only trigger an independent authoritative provider query. JSON acknowledgement success=true after handling; invalid authentication returns 401. No browser cookie/CSRF. Counter scope and external provider acceptance retain their separate gates.');
for(const path of ['/api/v1/payment-methods','/api/v1/bookings/{bookingId}/payment-attempts','/api/v1/bookings/{bookingId}/payment-attempts/latest','/api/v1/bookings/{bookingId}/payment-attempts/refresh','/api/v1/payments/webhooks/{provider}'])for(const entry of Object.values(paths[path]))entry['x-implementation-status']='implemented-g6';
op('/api/v1/tickets/mine','get','myTickets','TicketRights','CUSTOMER',null,'MyTickets','Principal-owned upcoming and open-window Tickets always retained. Recent history includes Showtime start plus 720 hours inclusive. Refund-aware rights and original recoverable QR.');
op('/api/v1/admin/staff/{staffId}/cinema','get','readStaffCinema','StaffAssignments','ADMIN',null,'Assignment','Read the current assignment and optimistic version. Unassigned Staff has null Cinema and version zero.');
op('/api/v1/admin/staff/{staffId}/cinema','put','assignStaffCinema','StaffAssignments','ADMIN','AssignmentInput','Assignment','Admin assignment requires the observed audit version. Reassignment preserves original sales.');
op('/api/v1/staff/showtimes/{showtimeId}/counter-seats','get','counterSeats','CounterSales','CINEMA_STAFF',null,'CounterSeats','Seat availability and server pricing in the Staff Cinema window.');
op('/api/v1/staff/bookings','get','counterBookings','CounterSales','CINEMA_STAFF',null,'CounterSalesPage','Current assigned Cinema, 25 rows per page.',{queryParams:[query('page',integer)]});
op('/api/v1/staff/bookings','post','createCounterHold','CounterSales','CINEMA_STAFF','CounterInput','CounterSale','Counter hold for a present group in the inclusive window. Buyer is separate from Staff. All seats acquired atomically.',{key:true});
op('/api/v1/staff/bookings/{bookingId}','get','readCounterBooking','CounterSales','CINEMA_STAFF',null,'CounterSale','Counter Booking in the current Cinema assignment.');
op('/api/v1/staff/bookings/{bookingId}/end','post','endCounterHold','CounterSales','CINEMA_STAFF',null,'HoldResult','End an unpaid hold without unresolved payment evidence.');
op('/api/v1/staff/bookings/{bookingId}/cash-receipt','post','confirmCounterCash','CounterSales','CINEMA_STAFF',null,'CounterCashReceipt','Record actual cash received in the assigned Cinema. Cash receipt, financial fact, Booking, seats and Ticket commit together.',{key:true});
op('/api/v1/staff/bookings/{bookingId}/ticket','get','counterTicketPrint','CounterSales','CINEMA_STAFF',null,'CounterTicket','Print/reprint the same paid Ticket without admitting anyone.');
op('/api/v1/staff/bookings/{bookingId}/payment-attempts','post','startCounterTransfer','CounterSales','CINEMA_STAFF',null,'Attempt','Start or replay the configured bank-transfer Attempt.',{key:true});
op('/api/v1/staff/bookings/{bookingId}/payment-attempts/latest','get','latestCounterTransfer','CounterSales','CINEMA_STAFF',null,'LatestAttempt','Read the latest authorized transfer Attempt.');
op('/api/v1/staff/bookings/{bookingId}/payment-attempts/refresh','post','refreshCounterTransfer','CounterSales','CINEMA_STAFF',null,'LatestAttempt','Reconcile authoritative evidence for the current Attempt.');
op('/api/v1/staff/bookings/{bookingId}/admission','post','admitCounterGroup','TicketValidation','CINEMA_STAFF',null,'CheckIn','Confirm the entire paid group separately. Backend derives Showtime, QR and group size from the Booking.',{key:true});
for(const [path,entries] of Object.entries(paths))
 if(path.startsWith('/api/v1/staff/bookings')||path.includes('/counter-seats')||path==='/api/v1/admin/staff/{staffId}/cinema')
  for(const entry of Object.values(entries)) entry['x-implementation-status']='implemented-g8';
op('/api/v1/staff/bookings/{bookingId}/purchase-status','get','staffPurchaseStatus','CounterSales','CINEMA_STAFF',null,'StaffPurchaseStatus','Exact Booking lookup in the Staff Cinema. Reads recorded collection and Ticket existence without exposing buyer data, provider credentials or Ticket QR.');
paths['/api/v1/staff/bookings/{bookingId}/purchase-status'].get['x-implementation-status']='implemented-g11';
op('/api/v1/bookings/{bookingId}/detail','post','openOwnedBookingDetail','BookingPurchases','CUSTOMER',null,'CheckoutResult','Read owned Booking details and record intentional access; passive checkout polling uses GET.');
paths['/api/v1/bookings/{bookingId}/detail'].post['x-implementation-status']='implemented-g11';
op('/api/v1/staff/bookings/{bookingId}/ticket','post','exportCounterTicket','CounterSales','CINEMA_STAFF',null,'CounterTicket','Read the original Counter Ticket for printing and record intentional export.');
paths['/api/v1/staff/bookings/{bookingId}/ticket'].post['x-implementation-status']='implemented-g11';
op('/api/v1/staff/showtimes','get','staffCheckInShowtimes','TicketValidation','CINEMA_STAFF',null,'StaffDashboard','Published Showtimes for the current Staff Cinema assignment.');
op('/api/v1/staff/check-ins/preview','post','previewTicket','TicketValidation','CINEMA_STAFF','PreviewInput','Preview','Sensitive QR stays in the body. Preview is read-only; confirmation rechecks rights and the Cinema window.');
op('/api/v1/staff/check-ins','post','confirmCheckIn','TicketValidation','CINEMA_STAFF','CheckInInput','CheckIn','Atomic online admission using E=N-A-R-B. Both Cinema window boundaries are inclusive. Identical replay returns the original audit receipt.',{key:true});
for(const path of ['/api/v1/tickets/mine','/api/v1/staff/showtimes','/api/v1/staff/check-ins/preview','/api/v1/staff/check-ins'])
 for(const entry of Object.values(paths[path])) entry['x-implementation-status']='implemented-g7';
schemas.RefundPage=object({items:{type:'array',items:ref('Refund')},hasMore:{type:'boolean'}});
schemas.ManualRefundQuote=object({amount:{type:'number'},currency:str});
schemas.ManualRefundConfirmation=object({expectedVersion:{type:'integer',format:'int64',minimum:1},
 reference:{...text,maxLength:200},occurredAt:instant});
op('/api/v1/bookings/{bookingId}/refund-options','get','refundOptions','CustomerRefunds','CUSTOMER',null,
 'RefundOptions','Owned Booking with authoritative cutoff, observed time and eligible original-price seats.');
op('/api/v1/bookings/{bookingId}/refund-requests','post','requestRefund','CustomerRefunds','CUSTOMER','RefundInput','Refund',
 'Own verified online purchase only, with zero admissions and strict pre-cutoff creation. Reserve captured price and seat rights atomically.',{key:true,status:201});
op('/api/v1/refund-requests','get','myRefundRequests','CustomerRefunds','CUSTOMER',null,'RefundPage',
 'Owned requests, including ongoing operations after cutoff or entry.',{queryParams:[query('page',integer)]});
op('/api/v1/admin/refund-requests','get','reviewRefundRequests','CustomerRefunds','ADMIN',null,'RefundPage',
 'Review Customer-originated requests.',{queryParams:[query('page',integer),query('status',str)]});
op('/api/v1/admin/refund-requests/{refundId}/decision','post','decideRefund','CustomerRefunds','ADMIN','DecisionInput','Refund',
 'Approve or reject an existing Customer request. Approval precedes manual transfer confirmation.',{key:true});
op('/api/v1/admin/refund-requests/{refundId}/manual-quote','get','manualRefundQuote','CustomerRefunds','ADMIN',null,'ManualRefundQuote',
 'Return the exact amount and currency for an approved refund that can be completed manually.');
op('/api/v1/admin/refund-requests/{refundId}/confirm-manual','post','confirmManualRefund','CustomerRefunds','ADMIN','ManualRefundConfirmation','Refund',
 'Record the completed transfer, release the affected seats and recognize the refund atomically.',{key:true});
for(const [path,entries] of Object.entries(paths))
 if(path.includes('refund-requests')||path.endsWith('/refund-options'))
  for(const entry of Object.values(entries)) entry['x-implementation-status']='implemented-g9';

const reportFilters=[query('from',date,true),query('to',date,true),query('cinemaId',uuid),query('method',{type:'string',enum:['CASH','BANK_TRANSFER','CARD','ALL'],default:'ALL'})];
op('/api/v1/admin/reports/revenue','get','revenueReport','BookingReports','ADMIN',null,'Report','BM22 trusted occurrence-date VND, Vietnam inclusive date filters/end next midnight exclusive. No future/pre-first-Cinema-opening dates. Source facts exclude TEST/SANDBOX/FAKE/demo, even under CARD/ALL. Adjustment effective first day of next open month.',{queryParams:reportFilters});
op('/api/v1/admin/reports/profit','get','profitReport','BookingReports','ADMIN',null,'Report','BM23 ended month: A by Showtime month, net external B/costs by occurrence/incurred month, explicit completeness and source trace. No loss clamping.',{queryParams:[query('month',{type:'string',pattern:'^[0-9]{4}-(0[1-9]|1[0-2])$'},true),query('cinemaId',uuid)]});
op('/api/v1/admin/reports/inputs','get','reportInputHistory','BookingReports','ADMIN',null,'InputRecordPage','Documented external input versions, including explicit zero versus missing.',{page:true,queryParams:[query('cinemaId',uuid),query('month',str)]});
op('/api/v1/admin/reports/inputs','post','recordReportInput','BookingReports','ADMIN','Input','InputRecord','VND, source/date/actor required; nonnegative costs; revision replaces contribution with history, never duplicates revenue. No fake Booking.',{key:true,status:201});
op('/api/v1/admin/reports/close','post','closeReportMonth','BookingReports','ADMIN','CloseInput','Report','One Cinema/month close matches V5 storage. Consistent ended complete/reconciled month; immutable version/source/cutoff. All-Cinema UI composes fixed snapshots through contract, never partially closes them silently.',{key:true,status:201});
op('/api/v1/admin/reports/{reportId}','get','reportVersion','BookingReports','ADMIN',null,'Report','Stable materialized draft/saved snapshot ID; retains filter/version/source context. Report GET does not rewrite source money or create adjustments.');
op('/api/v1/admin/reports/{reportId}/excel','get','exportReportExcel','BookingReports','ADMIN',null,null,'Same saved report ID/version/filters/cutoff as UI. Real XLSX, defend against formula injection. Closed exports never recompute.',{});
paths['/api/v1/admin/reports/{reportId}/excel'].get.responses['200'].content={'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet':{schema:{type:'string',format:'binary'}}};
op('/api/v1/admin/bookings/{bookingId}/archive-index','get','lookupArchiveIndex','BookingPurchases','ADMIN',null,'ArchiveIndex','Find archive status by exact Booking reference across all dates.');
paths['/api/v1/admin/bookings/{bookingId}/archive-index'].get['x-implementation-status']='implemented-g11';
op('/api/v1/admin/bookings/{bookingId}/archive-retrieval','post','requestArchiveRetrieval','BookingPurchases','ADMIN',null,'ArchiveRequest','Idempotent read-only detail request with a 24-hour deadline and actor audit. The operator exports the verified package separately.',{key:true,status:201});
paths['/api/v1/admin/bookings/{bookingId}/archive-retrieval'].post['x-implementation-status']='implemented-g11';
const spec={openapi:'3.0.3',info:{title:'Movie Ticket G0 target contracts',version:'0.1.0-design',description:'DESIGN ONLY. New operations are not implemented. x-policy-gate marks blocked detail. Existing endpoints are not redefined except explicitly marked target revisions. See docs/design/g0-http-contracts.md and tests/traceability/g0-contract-mapping.md.'},servers:[{url:'/'}],paths,components:{securitySchemes:{sessionCookie:{type:'apiKey',in:'cookie',name:'JSESSIONID',description:'Spring HTTP-only secure session. Active role/verification/ownership and Staff assignment enforced server-side.'},csrfToken:{type:'apiKey',in:'header',name:'X-CSRF-TOKEN',description:'Obtain via existing GET /api/v1/identity/csrf; required for browser session mutations.'},providerAuthentication:{type:'apiKey',in:'header',name:'Authorization',description:'Placeholder transport only; each provider adapter must define and verify actual headers/signatures/raw bytes. Not a shared browser API key.'}},parameters,schemas,responses:sharedResponses},'x-mapping':'../../tests/traceability/g0-contract-mapping.md'};
// Detect invalid internal references/duplicate operations and incomplete authorization.
spec.info.version='0.9.0-g9';
spec.info.description='Target contracts with G1-G9 runtime schemas, including Customer refund requests and manual confirmation. Other operations retain their declared implementation status. PayPal Sandbox acceptance is deferred by the owner; implementation markers do not claim provider smoke success or deployment. See docs/design/g0-http-contracts.md and docs/reports/g6-implementation.md.';
const operationIds=new Set();
function visit(value){if(!value||typeof value!=='object')return;if(value.$ref){assert(value.$ref.startsWith('#/'));let target=spec;for(const part of value.$ref.slice(2).split('/'))target=target?.[part];assert(target,`Missing ${value.$ref}`);}for(const child of Object.values(value))visit(child);}
visit(spec);
for(const [path,item] of Object.entries(paths))for(const [method,entry] of Object.entries(item)){
 assert(path.startsWith('/api/v1/'));assert(!operationIds.has(entry.operationId));operationIds.add(entry.operationId);
 assert(entry['x-owner']&&entry['x-implementation-status']);
 if(method!=='get'&&entry['x-role']!=='PROVIDER')assert(entry.security[0].csrfToken);
}
const target='docs/api/g0-openapi.json';
const content=JSON.stringify(spec,null,2)+'\n';
if(process.argv.includes('--check'))assert.equal(await readFile(target,'utf8'),content,'Regenerate G0 OpenAPI');
else {await mkdir('docs/api',{recursive:true});await writeFile(target,content);}
console.log(`${operationIds.size} G0 operations: references, unique IDs, versioned paths and mutation CSRF checked.`);
