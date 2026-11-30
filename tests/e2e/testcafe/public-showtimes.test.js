import {ClientFunction,RequestMock,Selector} from 'testcafe';
const base=process.env.FRONTEND_URL;
const headers={'content-type':'application/json'};
const movie={id:'11111111-1111-1111-1111-111111111111',slug:'public-film',title:'Public film',genres:[],durationMinutes:120,ageRating:'P',posterUrl:'/images/chronicles-of-dust.png',description:'UI fixture'};
let fail=false,mixed=false,seen=[];
const row={id:'22222222-2222-2222-2222-222222222222',movieId:movie.id,movieTitle:movie.title,locationId:'north',locationName:'North',cinemaId:'cinema',cinemaName:'Cinema',hallId:'hall',hallName:'Hall',startsAt:'2037-07-31T17:00:00Z',endsAt:'2037-07-31T19:00:00Z',basePrice:'100000.00',currency:'VND',availability:{total:2,available:2,held:0,booked:0,status:'AVAILABLE'}};
const api=RequestMock()
 .onRequestTo(/\/api\/v1\/movies\?/).respond({items:[],total:0,page:0,size:20},200,headers)
 .onRequestTo(/\/api\/v1\/genres$/).respond([],200,headers)
 .onRequestTo(/\/api\/v1\/identity\/me$/).respond({},401,headers)
 .onRequestTo(/\/api\/v1\/movies\/public-film$/).respond(movie,200,headers)
 .onRequestTo(/\/api\/v1\/locations$/).respond([{id:'north',name:'North'},{id:'south',name:'South'}],200,headers)
 .onRequestTo(/\/api\/v1\/cinemas$/).respond([{id:'cinema',name:'Cinema',locationId:'north'},{id:'other',name:'Other cinema',locationId:'south'}],200,headers)
 .onRequestTo(/\/api\/v1\/showtimes\?/).respond((request,response)=>{
  const params=Object.fromEntries(new URL(request.url).searchParams);seen.push(params);
  if(fail){response.statusCode=503;response.setBody('{}');return;}
  const rows=mixed?[row,
   {...row,id:'33333333-3333-4333-8333-333333333333',startsAt:'2037-07-31T19:00:00Z',availability:{total:2,available:0,held:0,booked:2,status:'SOLD_OUT'}},
   {...row,id:'44444444-4444-4444-8444-444444444444',startsAt:'2037-07-31T21:00:00Z',availability:{total:2,available:0,held:2,booked:0,status:'TEMPORARILY_UNAVAILABLE'}}]:[row];
  response.setBody(JSON.stringify({items:params.locationId==='south'?[]:rows,total:mixed?3:41,page:Number(params.page),size:20,serverTime:'2037-07-01T00:00:00Z'}));
 },200,headers);
// Vietnam has crossed midnight while UTC is still July 31.
const fixedClock=`const NativeDate=Date;const fixedNow=NativeDate.parse('2037-07-31T17:00:00Z');window.Date=class extends NativeDate{constructor(...args){super(...(args.length?args:[fixedNow]));}static now(){return fixedNow;}};`;
fixture('Public Showtime UI failure and filter regression (mocked transport only)').page(base).requestHooks(api)
 .clientScripts({content:fixedClock}).beforeEach(()=>{fail=false;mixed=false;seen=[];});

test('Only Cinema remains in filters; past and invalid date links use today in Vietnam',async t=>{
 for(const on of ['2000-01-01','2037-07-31','2038-02-30','invalid']){
  await t.navigateTo(base+'/movie-showtime?movie=public-film&on='+on+'&page=2')
   .expect(Selector('[data-public-showtime-id]').count).eql(1)
   .expect(Selector('.date-options button').nth(0).getAttribute('aria-label')).eql('Showtimes on 2037-08-01')
   .expect(Selector('.date-options button').nth(0).getAttribute('aria-pressed')).eql('true');
  const query=await ClientFunction(()=>Object.fromEntries(new URLSearchParams(location.search)))();
  await t.expect(query.on).eql('2037-08-01').expect(query.page).eql(undefined);
 }
 await t.expect(seen.every(query=>query.on==='2037-08-01'&&query.page==='0')).ok()
  .expect(Selector('.showtime-filters select').count).eql(1)
  .expect(Selector('.showtime-filters label, .showtime-filters input, .showtime-filters button').count).eql(0);
});

test('Future dates cross year boundaries and keep Cinema when changing day',async t=>{
 await t.navigateTo(base+'/movie-showtime?movie=public-film&on=2037-12-31&cinemaId=cinema&page=1')
  .expect(Selector('.date-options button').nth(1).getAttribute('aria-label')).eql('Showtimes on 2038-01-01')
  .click(Selector('.date-options button').nth(1))
  .expect(Selector('.date-options button').nth(1).getAttribute('aria-pressed')).eql('true');
 const query=await ClientFunction(()=>Object.fromEntries(new URLSearchParams(location.search)))();
 await t.expect(query.on).eql('2038-01-01').expect(query.cinemaId).eql('cinema').expect(query.page).eql(undefined);
});

test('Grouped Hall times retain separate availability and real Showtime IDs',async t=>{
 mixed=true;
 await t.navigateTo(base+'/movie-showtime?movie=public-film&on=2037-08-01')
  .expect(Selector('[data-public-showtime-id]').count).eql(3)
  .expect(Selector('.cinema-showtimes').count).eql(1);
 const rows=Selector('[data-public-showtime-id]');
 await t.expect(rows.withText('Sold Out').find('button').hasAttribute('disabled')).ok()
  .expect(rows.withText('Sold Out').find('a').exists).notOk()
  .expect(rows.withText('Temporarily unavailable').find('button').hasAttribute('disabled')).ok()
  .expect(rows.withText('Temporarily unavailable').innerText).notContains('Sold Out')
  .expect(rows.withText('2 seats available').find('a').getAttribute('href')).eql('/seat-selection?showtime='+row.id);
});

test('Query failure shows retry and recovers without stale links',async t=>{
 fail=true;
 await t.navigateTo(base+'/movie-showtime?movie=public-film&on=2037-08-01')
  .expect(Selector('section[aria-label="Showtimes"] [role="alert"]').innerText).contains('could not be loaded')
  .expect(Selector('[data-public-showtime-id]').count).eql(0);
 fail=false;
 await t.click(Selector('section[aria-label="Showtimes"] button').withExactText('Try again'))
  .expect(Selector('[data-public-showtime-id]').count).eql(1)
  .expect(Selector('[data-public-showtime-id]').innerText).contains('1 Aug 2037, 00:00');
});

test('Pagination and Location changes preserve Movie/date and reset Cinema/page',async t=>{
 await t.navigateTo(base+'/movie-showtime?movie=public-film&on=2037-08-01&locationId=north&cinemaId=cinema&page=1')
  .expect(Selector('nav[aria-label="Showtime pages"]').innerText).contains('Page 2')
  .click(Selector('nav[aria-label="Showtime pages"] button').withExactText('Next'))
  .expect(Selector('nav[aria-label="Showtime pages"]').innerText).contains('Page 3')
  .click(Selector('.location-button')).click(Selector('.location-menu button').withExactText('South'))
  .expect(Selector('select[aria-label="Showtime Cinema"]').value).eql('')
  .expect(Selector('select[aria-label="Showtime Cinema"] option').withExactText('Cinema').exists).notOk()
  .expect(Selector('select[aria-label="Showtime Cinema"] option').withExactText('Other cinema').exists).ok()
  .expect(Selector('[data-public-showtime-id]').count).eql(0)
  .expect(Selector('nav[aria-label="Showtime pages"]').innerText).contains('Page 1');
 const params=await ClientFunction(()=>Object.fromEntries(new URLSearchParams(location.search)))();
 await t.expect(params).eql({movie:'public-film',on:'2037-08-01',locationId:'south'});
 await t.expect(seen.some(query=>query.movieId===movie.id&&query.locationId==='south'&&query.on==='2037-08-01'&&query.page==='0'&&!query.cinemaId)).ok();
});
