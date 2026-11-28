import {ClientFunction,RequestMock,Selector} from 'testcafe';
const base=process.env.FRONTEND_URL;
const headers={'content-type':'application/json'};
const movie={id:'11111111-1111-1111-1111-111111111111',slug:'public-film',title:'Public film',genres:[],durationMinutes:120,ageRating:'P',posterUrl:'/images/chronicles-of-dust.png',description:'UI fixture'};
let fail=false,seen=[];
const row={id:'22222222-2222-2222-2222-222222222222',movieId:movie.id,movieTitle:movie.title,locationId:'north',locationName:'North',cinemaId:'cinema',cinemaName:'Cinema',hallId:'hall',hallName:'Hall',startsAt:'2037-07-31T17:00:00Z',endsAt:'2037-07-31T19:00:00Z',basePrice:'100000.00',currency:'VND',availability:{total:2,available:2,held:0,booked:0,status:'AVAILABLE'}};
const api=RequestMock()
 .onRequestTo(/\/api\/v1\/identity\/me$/).respond({},401,headers)
 .onRequestTo(/\/api\/v1\/movies\/public-film$/).respond(movie,200,headers)
 .onRequestTo(/\/api\/v1\/locations$/).respond([{id:'north',name:'North'},{id:'south',name:'South'}],200,headers)
 .onRequestTo(/\/api\/v1\/cinemas$/).respond([{id:'cinema',name:'Cinema',locationId:'north'},{id:'other',name:'Other cinema',locationId:'south'}],200,headers)
 .onRequestTo(/\/api\/v1\/showtimes\?/).respond((request,response)=>{
  const params=Object.fromEntries(new URL(request.url).searchParams);seen.push(params);
  if(fail){response.statusCode=503;response.setBody('{}');return;}
  response.setBody(JSON.stringify({items:params.locationId==='south'?[]:[row],total:41,page:Number(params.page),size:20,serverTime:'2037-07-01T00:00:00Z'}));
 },200,headers);
fixture('Public Showtime UI failure and filter regression (mocked transport only)').page(base).requestHooks(api).beforeEach(()=>{fail=false;seen=[];});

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
  .click(Selector('select[aria-label="Showtime Location"]')).click(Selector('select[aria-label="Showtime Location"] option').withExactText('South'))
  .expect(Selector('select[aria-label="Showtime Cinema"]').value).eql('')
  .expect(Selector('[data-public-showtime-id]').count).eql(0)
  .expect(Selector('nav[aria-label="Showtime pages"]').innerText).contains('Page 1');
 const params=await ClientFunction(()=>Object.fromEntries(new URLSearchParams(location.search)))();
 await t.expect(params).eql({movie:'public-film',on:'2037-08-01',locationId:'south'});
 await t.expect(seen.some(query=>query.movieId===movie.id&&query.locationId==='south'&&query.on==='2037-08-01'&&query.page==='0'&&!query.cinemaId)).ok();
});
