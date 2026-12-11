import {ClientFunction,RequestMock,Selector} from 'testcafe';

const base=process.env.FRONTEND_URL,headers={'content-type':'application/json'};
const movieId='11111111-1111-4111-8111-111111111111',showtimeId='22222222-2222-4222-8222-222222222222',bookingId='33333333-3333-4333-8333-333333333333';
const screening={id:showtimeId,movieId,movieTitle:'Layout fixture film',locationId:'location',locationName:'District',cinemaId:'cinema',cinemaName:'Cinema',hallId:'hall',hallName:'Hall A',startsAt:'2037-08-01T12:00:00Z',endsAt:'2037-08-01T14:00:00Z',basePrice:'100000.00',currency:'VND',availability:{total:36,available:36,held:0,booked:0,status:'AVAILABLE'}};
const hold={id:bookingId,showtimeId,status:'HELD',deadline:'2037-08-01T11:10:00Z',total:'200000.00',currency:'VND',settingsVersion:1,maxSeats:10,holdMinutes:10,refundMinutes:180,seatIds:['seat-1','seat-2']};
const serverTime='2037-08-01T11:00:00Z';
const summary={movieId,movieTitle:screening.movieTitle,cinema:screening.cinemaName,hall:screening.hallName,startsAt:screening.startsAt,seatLabels:['A1','A2']};
const fixtureApi=RequestMock()
 .onRequestTo(/\/api\/v1\/movies\?/).respond({items:[],total:0,page:0,size:20},200,headers)
 .onRequestTo(/\/api\/v1\/genres$/).respond([],200,headers)
 .onRequestTo(/\/api\/v1\/identity\/me$/).respond({status:'AUTHENTICATED',user:{id:'customer',fullName:'Layout Customer',role:'CUSTOMER'}},200,headers)
 .onRequestTo(/\/api\/v1\/locations$/).respond([{id:'location',name:'District'}],200,headers)
 .onRequestTo(/\/api\/v1\/cinemas$/).respond([{id:'cinema',locationId:'location',name:'Cinema'}],200,headers)
 .onRequestTo(new RegExp('/api/v1/movies/'+movieId+'$')).respond({id:movieId,title:screening.movieTitle,slug:'layout-fixture',description:'A synthetic screening used to inspect the actual booking layout.',posterUrl:'/images/chronicles-of-dust.png',durationMinutes:120,genres:['Drama'],ageRating:'P'},200,headers)
 .onRequestTo(/\/api\/v1\/showtimes\?/).respond({items:Array.from({length:6},(_,n)=>({...screening,id:showtimeId.slice(0,-1)+n})),total:6,page:0,size:20,serverTime},200,headers)
 .onRequestTo(new RegExp('/api/v1/showtimes/'+showtimeId+'/seats$')).respond({customerId:'customer',screening,seats:Array.from({length:72},(_,n)=>({id:'seat-'+n,code:String.fromCharCode(65+Math.floor(n/12))+(n%12+1),row:String.fromCharCode(65+Math.floor(n/12)),column:n%12+1,state:'AVAILABLE'})),holds:[hold],maxSeats:10,serverTime},200,headers)
 .onRequestTo(new RegExp('/api/v1/bookings/'+bookingId+'$')).respond({hold,serverTime,summary},200,headers)
 .onRequestTo(/\/api\/v1\/payment-methods$/).respond({methods:['BANK_TRANSFER','CARD']},200,headers)
 .onRequestTo(new RegExp('/api/v1/bookings/'+bookingId+'/payment-attempts/latest$')).respond({attempt:null},200,headers);

const layout=ClientFunction(()=>{
 const header=document.querySelector('.site-header'),main=document.querySelector('main');
 let host=main;while(host&&getComputedStyle(host).overflowY!=='auto'&&getComputedStyle(host).overflowY!=='scroll')host=host.parentElement;
 return {headerBottom:header.getBoundingClientRect().bottom,contentTop:main.querySelector('h1').getBoundingClientRect().top,
  headerPosition:getComputedStyle(header).position,scrollHost:!!host,overflows:host?host.scrollHeight>host.clientHeight:false,
  fits:document.documentElement.scrollWidth<=innerWidth};
});
const scrollToEnd=ClientFunction(()=>{
 const host=document.querySelector('.customer-booking-page');host.scrollTop=host.scrollHeight;
});
const bottomVisible=ClientFunction(()=>{
 const host=document.querySelector('.customer-booking-page');
 const end=(document.querySelector('[aria-label="Showtimes"]')||document.querySelector('main')).lastElementChild.getBoundingClientRect();
 return host.scrollTop>0&&end.bottom<=innerHeight&&end.top>=document.querySelector('.site-header').getBoundingClientRect().bottom;
});
fixture('Real customer booking styles and scroll layout').page(base).requestHooks(fixtureApi);
for(const [name,path] of [['showtimes',`/movie-showtime?movie=${movieId}&on=2037-08-01`],['seats',`/seat-selection?showtime=${showtimeId}`],['checkout',`/ticket-checkout?booking=${bookingId}`]]){
 test(name+' loads its styles, clears the fixed header and scrolls on mobile',async t=>{
  await t.resizeWindow(1440,1000).navigateTo(base+path).expect(Selector('h1').innerText).contains(name==='checkout'?'Secure Payment':screening.movieTitle);
  if(name==='checkout'){
   const summaryCard=Selector('aside').withText('Booking Summary');
   await t.expect(summaryCard.innerText).contains(screening.movieTitle.toUpperCase())
    .expect(summaryCard.innerText).contains('A1, A2')
    .expect(summaryCard.innerText).contains('200.000')
    .expect(summaryCard.find('button').withText(/Purchase Tickets/i).hasAttribute('disabled')).notOk()
    .expect(Selector('input[type="radio"][value="BANK_TRANSFER"]').checked).ok()
    .expect(Selector('input[autocomplete^="cc-"]').exists).notOk()
    .expect(Selector('main').innerText).notContains('Service Booking Fee');
   const card=Selector('input[type="radio"][value="CARD"]');
   await t.click(card).expect(card.checked).ok()
    .expect(Selector('input[autocomplete^="cc-"]').exists).notOk()
    .pressKey('up').expect(Selector('input[type="radio"][value="BANK_TRANSFER"]').checked).ok();
   const aligned=await ClientFunction(()=>{
    const payment=document.querySelector('.live-checkout-payment').getBoundingClientRect();
    const summary=document.querySelector('.live-checkout-summary').getBoundingClientRect();
    return Math.abs(summary.top-payment.top)<1&&summary.left>payment.right;
   })();
   await t.expect(aligned).ok('Checkout summary sits to the right of payment');
  }
  await t.takeScreenshot('booking-layout-'+name+'-desktop.png');
  const desktop=await layout();await t.expect(desktop.headerPosition).eql('fixed').expect(desktop.contentTop>=desktop.headerBottom+16).ok('Content is covered by the fixed site header')
   .expect(desktop.scrollHost).ok('Booking content has no scrollable page container');
  if(name==='seats'){
   await t.expect(ClientFunction(()=>{
    const screen=document.querySelector('.cinema-seat-screen').getBoundingClientRect();
    const row=document.querySelector('.cinema-seat-row').getBoundingClientRect();
    const continueButton=document.querySelector('.live-seat-summary .booking-primary');
    const hold=document.querySelector('[aria-label="Booking hold"]');
    const midpoint=(screen.left+screen.right)/2;
    return Math.abs(midpoint-(row.left+row.right)/2)<1&&Math.abs(midpoint-innerWidth/2)>20
      &&Boolean(continueButton.compareDocumentPosition(hold)&Node.DOCUMENT_POSITION_FOLLOWING);
   })()).ok('Seats align to Screen, and the payment action precedes the hold');
   await t.click(Selector('.steps button').withText('Showtimes & Tickets'))
    .expect(ClientFunction(()=>new URLSearchParams(location.search).get('movie'))()).eql(movieId)
    .navigateTo(base+path);
  }
  if(name==='showtimes'){
   const columns=await ClientFunction(()=>{
    const hero=document.querySelector('.showtime-hero').getBoundingClientRect(),poster=document.querySelector('.showtime-movie').getBoundingClientRect(),details=document.querySelector('.showtime-details').getBoundingClientRect();
    const content=document.querySelector('.showtime-content'),style=getComputedStyle(content);
    const expectedPoster=(content.clientWidth-parseFloat(style.paddingLeft)-parseFloat(style.paddingRight))*.304878;
    return {heroHeight:hero.height,posterWidth:poster.width,expectedPoster,gap:details.left-poster.right,aligned:Math.abs(poster.top-details.top)<1};
   })();
   await t.expect(Math.abs(columns.heroHeight-320)<1).ok().expect(Math.abs(columns.posterWidth-columns.expectedPoster)<1).ok()
    .expect(Math.abs(columns.gap-48)<1).ok().expect(columns.aligned).ok()
    .expect(Selector('.date-options button').count).eql(5);
   const tomorrow=Selector('.date-options button').nth(1);
   await t.click(tomorrow).expect(tomorrow.getAttribute('aria-pressed')).eql('true');
   const selectedDay=await ClientFunction(()=>new URLSearchParams(location.search).get('on'))();
   await t.expect(selectedDay).eql('2037-08-02');
   await t.click(Selector('.date-options button').nth(0));
  }
  await t.resizeWindow(375,667);const mobile=await layout();
  await t.expect(mobile.fits).ok('Booking page overflows the viewport').expect(mobile.scrollHost&&mobile.overflows).ok('Long booking page is clipped instead of scrollable');
  if(name==='showtimes')await t.expect(await ClientFunction(()=>document.querySelector('.showtime-hero').getBoundingClientRect().top>=document.querySelector('.site-header').getBoundingClientRect().bottom)()).ok('Mobile header covers the banner');
  if(name==='checkout')await t.expect(await ClientFunction(()=>{
   const payment=document.querySelector('.live-checkout-payment').getBoundingClientRect();
   const summary=document.querySelector('.live-checkout-summary').getBoundingClientRect();
   return summary.top>=payment.bottom&&summary.width===payment.width;
  })()).ok('Checkout summary stacks below payment on mobile');
  const action=Selector(name==='showtimes'?'.booking-action':'.booking-primary');
  await t.expect(parseFloat(await action.getStyleProperty('min-height'))).gte(44);
  await t.takeScreenshot('booking-layout-'+name+'-mobile.png');
  if(name==='seats'){
   const seat=Selector('[data-seat-id="seat-11"]');
   await t.click(seat).expect(seat.getAttribute('aria-pressed')).eql('true').click(seat).expect(seat.getAttribute('aria-pressed')).eql('false');
  }
  await scrollToEnd();await t.expect(bottomVisible()).ok('Actions at the end of the page remain inaccessible');
 });
}
