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
