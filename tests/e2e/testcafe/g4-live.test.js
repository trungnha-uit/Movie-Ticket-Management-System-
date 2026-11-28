import {ClientFunction,Selector} from 'testcafe';
const base=process.env.FRONTEND_URL;
fixture('G4 real Scheduling backend and isolated PostgreSQL').page(base);
async function login(t){
 await t.navigateTo(base+'/login?returnTo=%2Fadmin%2Fshowtimes')
  .typeText(Selector('input[type="email"]'),'g4-browser-admin@example.test')
  .typeText(Selector('input[type="password"]'),'G4BrowserTests2026!').click(Selector('button[type="submit"]'))
  .expect(Selector('h1').innerText).eql('Showtime management');
}
async function choices(t){
 for(const [id,name] of [['movie','G4 browser film'],['location','G4 browser district'],['cinema','G4 browser Cinema'],['hall','G4 Hall A']])
  await t.click(Selector('#showtime-'+id)).click(Selector('#showtime-'+id+' option').withExactText(name));
}
test('Admin creates, edits and removes a real Showtime with Vietnam time, captured buffer and physical inventory',async t=>{
 await login(t);await choices(t);
 await t.typeText(Selector('#showtime-filter-date'),'2035-04-01');
 await t.typeText(Selector('#showtime-start'),'2035-04-01T19:00:00',{replace:true})
  .typeText(Selector('#showtime-price'),'100000')
  .click(Selector('#showtime-form button[type="submit"]'))
  .expect(Selector('[role="status"]').withText('Showtime draft saved.').exists).ok();
 const created=await ClientFunction(()=>fetch('/api/v1/admin/showtimes?on=2035-04-01&size=100').then(r=>r.json()).then(p=>p.items.find(s=>s.status==='DRAFT'&&s.movieTitle==='G4 browser film')))();
 await t.expect(created.startsAt).eql('2035-04-01T12:00:00Z').expect(created.capturedBufferMinutes).eql(15);
 const row=Selector(`tr[data-showtime-id="${created.id}"]`);
 await t.click(row.find('button').withExactText('Edit'))
  .expect(Selector('#showtime-start').value).eql('2035-04-01T19:00')
  .typeText(Selector('#showtime-price'),'125000',{replace:true})
  .click(Selector('#showtime-status')).click(Selector('#showtime-status option').withExactText('PUBLISHED'))
  .click(Selector('#showtime-form button[type="submit"]'))
  .expect(row.innerText).contains('PUBLISHED').expect(row.innerText).contains('125000')
  .click(row.find('button').withExactText('Remove'))
  .click(Selector('button').withExactText('Confirm remove'))
  .expect(row.innerText).contains('REMOVED');
 await t.takeScreenshot('g4-admin-showtime.png');
});

test('Overlap shows the conflicting buffered interval and permits correction at the exact boundary',async t=>{
 await login(t);await choices(t);
 await t.typeText(Selector('#showtime-filter-date'),'2035-05-01')
  .typeText(Selector('#showtime-start'),'2035-05-01T19:00:00',{replace:true}).typeText(Selector('#showtime-price'),'100000')
  .click(Selector('#showtime-form button[type="submit"]')).expect(Selector('[role="status"]').withText('Showtime draft saved.').exists).ok();
 await choices(t);
 await t.typeText(Selector('#showtime-start'),'2035-05-01T21:14:00',{replace:true}).typeText(Selector('#showtime-price'),'100000')
  .click(Selector('#showtime-form button[type="submit"]'))
  .expect(Selector('[role="alert"]').innerText).contains('Conflict:').expect(Selector('[role="alert"]').innerText).contains('21:15')
  .expect(Selector('#showtime-start').value).eql('2035-05-01T21:14');
 await t.typeText(Selector('#showtime-start'),'2035-05-01T21:15:00',{replace:true})
  .click(Selector('#showtime-form button[type="submit"]')).expect(Selector('[role="status"]').withText('Showtime draft saved.').exists).ok();
 const observed=await ClientFunction(()=>fetch('/api/v1/admin/showtimes?on=2035-05-01&size=100').then(r=>r.json()).then(p=>p.items.filter(s=>s.status==='DRAFT'&&s.movieTitle==='G4 browser film')))();
 await t.expect(observed.length).eql(2).expect(observed[1].startsAt).eql(observed[0].bufferEndsAt);
});

test('Anonymous buyer filters real screenings, distinguishes booked and held, and follows a real ID without reserving',async t=>{
 const slug=process.env.G4_PUBLIC_SLUG;
 await t.navigateTo(base+'/movie-showtime?movie='+slug+'&on=2037-08-01')
  .expect(Selector('.showtime-hero h1').innerText).eql('G4 public film')
  .expect(Selector('[data-public-showtime-id]').count).eql(3);
 const rows=Selector('[data-public-showtime-id]');
 const sold=rows.withText('Sold Out'),held=rows.withText('Temporarily unavailable'),available=rows.withText('2 seats available');
 await t.expect(sold.count).eql(1).expect(sold.find('button').hasAttribute('disabled')).ok().expect(sold.find('a').count).eql(0)
  .expect(held.count).eql(1).expect(held.innerText).notContains('Sold Out').expect(held.find('button').hasAttribute('disabled')).ok()
  .expect(available.innerText).contains('1 Aug 2037, 00:00');
 const observed=await ClientFunction(slug=>fetch('/api/v1/movies/'+slug).then(r=>r.json())
  .then(movie=>fetch('/api/v1/showtimes?movieId='+movie.id+'&on=2037-08-01').then(r=>r.json())))(slug);
 const first=observed.items.find(row=>row.availability.status==='AVAILABLE');
 await t.expect(available.find('a').getAttribute('href')).eql('/seat-selection?showtime='+first.id);
 await t.click(Selector('select[aria-label="Showtime Location"]')).click(Selector('select[aria-label="Showtime Location"] option').withExactText('G4 browser district'))
  .click(Selector('select[aria-label="Showtime Cinema"]')).click(Selector('select[aria-label="Showtime Cinema"] option').withExactText('G4 browser Cinema'))
  .expect(rows.count).eql(3).click(available.find('a'))
  .expect(Selector('[data-screening-id]').getAttribute('data-screening-id')).eql(first.id)
  .expect(Selector('main').innerText).contains('No seats have been reserved.')
  .expect(Selector('.seat-selection-seat').exists).notOk()
  .click(Selector('a').withExactText('Change showtime'))
  .expect(rows.count).eql(3);
 await t.typeText(Selector('input[aria-label="Showtime date"]'),'2037-08-02',{replace:true})
  .expect(Selector('section[aria-label="Showtimes"]').innerText).contains('No upcoming showtimes match these filters.')
  .typeText(Selector('input[aria-label="Showtime date"]'),'2037-08-01',{replace:true})
  .expect(rows.count).eql(3);
 const after=await ClientFunction(id=>fetch('/api/v1/showtimes/'+id).then(r=>r.json()))(first.id);
 await t.expect(after.screening.availability.available).eql(2);
});

test('A missing real Showtime never falls back to demo inventory',async t=>{
 await t.navigateTo(base+'/seat-selection?showtime=00000000-0000-0000-0000-000000000001&movie=chronicles-of-dust&time=19:00')
  .expect(Selector('main [role="alert"]').innerText).contains('This showtime is no longer available.')
  .expect(Selector('.seat-selection-seat').exists).notOk()
  .expect(Selector('button').withExactText('PROCEED TO CHECKOUT').exists).notOk();
});
