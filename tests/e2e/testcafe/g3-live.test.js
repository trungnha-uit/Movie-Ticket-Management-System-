import { ClientFunction, Selector } from 'testcafe';

const base = process.env.FRONTEND_URL;
fixture('G3 real backend and isolated PostgreSQL').page(base);

test('Admin creates and edits Movie, public catalog reads it, archive removes active details', async t => {
 const title = `G3 browser film ${Date.now()}`;
 await t.navigateTo(base+'/login?returnTo=%2Fadmin%2Fmovies')
  .typeText(Selector('input[type="email"]'),'g3-browser-admin@example.test')
  .typeText(Selector('input[type="password"]'),'G3BrowserTests2026!')
  .click(Selector('button[type="submit"]'))
  .click(Selector('button').withExactText('Add movie'));
 for (const [id,value] of Object.entries({'movie-title':title,'movie-description':'Browser to database synopsis','movie-duration':'120','movie-age-rating':'P','movie-genres':'Drama','movie-poster':base+'/images/chronicles-of-dust.png'})) {
  await t.typeText(Selector('#'+id),value,{replace:true});
 }
 await t.click(Selector('dialog button[type="submit"]'))
  .expect(Selector('#movies-panel').withText(title).exists).ok();
 const row = Selector('#movies-panel tbody tr').withText(title);
 await t.click(row.find('button').withExactText('Edit'))
  .typeText(Selector('#movie-title'),title+' edited',{replace:true})
  .click(Selector('dialog button[type="submit"]'))
  .expect(Selector('#movies-panel').withText(title+' edited').exists).ok();
 const slug = await row.find('td').nth(0).find('span').nth(1).innerText;
 await t.navigateTo(base+'/movie-list')
  .typeText(Selector('input[type="search"]'),title)
  .expect(Selector('main').withText(title+' edited').exists).ok()
  .navigateTo(base+'/movie-showtime?movie='+encodeURIComponent(slug))
  .expect(Selector('h1').innerText).eql(title+' edited')
  .expect(Selector('main').innerText).contains('Browser to database synopsis');
 await t.navigateTo(base+'/admin/movies').typeText(Selector('input[aria-label="Search movies"]'),title)
  .click(Selector('button').withExactText('Search'))
  .click(Selector('#movies-panel tbody tr').withText(title).find('button').withExactText('Archive'))
  .expect(Selector('#movies-panel tbody tr').withText(title).innerText).contains('ARCHIVED');
 await t.navigateTo(base+'/movie-showtime?movie='+encodeURIComponent(slug))
  .expect(Selector('h1').innerText).eql('This scene is missing');
 const response = await ClientFunction(slug=>fetch('/api/v1/movies/'+slug).then(r=>r.status))(slug);
 await t.expect(response).eql(404);
});

test('Admin configures Location, Cinema and Hall with exact predefined seats',async t=>{
 const suffix=String(Date.now());
 const location='G3 district '+suffix,cinema='G3 Cinema '+suffix,hall='G3 Hall '+suffix;
 await t.navigateTo(base+'/login?returnTo=%2Fadmin%2Fvenues')
  .typeText(Selector('input[type="email"]'),'g3-browser-admin@example.test')
  .typeText(Selector('input[type="password"]'),'G3BrowserTests2026!')
  .click(Selector('button[type="submit"]'))
  .expect(Selector('h1').innerText).eql('Venue management')
  .typeText(Selector('#venue-location-name'),location)
  .typeText(Selector('#venue-location-code'),'g3-'+suffix)
  .click(Selector('#location-form button[type="submit"], #location-form button').withExactText('Add Location'))
  .expect(Selector('#venue-cinema-location option').withText(location).exists).ok()
  .click(Selector('#venue-cinema-location')).click(Selector('#venue-cinema-location option').withText(location))
  .typeText(Selector('#venue-cinema-name'),cinema)
  .typeText(Selector('#venue-cinema-address'),'Synthetic cinema address')
  .typeText(Selector('#venue-opens'),'30').typeText(Selector('#venue-closes'),'15')
  .click(Selector('#cinema-form button').withExactText('Add Cinema'))
  .expect(Selector('#venue-hall-cinema option').withText(cinema).exists).ok()
  .click(Selector('#venue-hall-cinema')).click(Selector('#venue-hall-cinema option').withText(cinema))
  .typeText(Selector('#venue-hall-name'),hall)
  .click(Selector('#venue-hall-layout')).click(Selector('#venue-hall-layout option').withText('G3 browser template'))
  .click(Selector('#hall-form button').withExactText('Add Hall'))
  .expect(Selector('li').withText(hall).innerText).contains('2 seats');
 const hierarchy=await ClientFunction(()=>fetch('/api/v1/admin/venues').then(r=>r.json()))();
 const room=hierarchy.halls.find(h=>h.name===hall);
 const theater=hierarchy.cinemas.find(c=>c.id===room.cinemaId);
 await t.expect(room.seatCount).eql(2).expect(theater.name).eql(cinema)
  .expect(theater.opensBeforeMinutes).eql(30).expect(theater.closesAfterMinutes).eql(15)
  .expect(hierarchy.locations.find(l=>l.id===theater.locationId).name).eql(location);
 await t.click(Selector('li').withText(hall).find('button').withExactText('Edit name'))
  .typeText(Selector('#venue-hall-name'),hall+' renamed',{replace:true})
  .click(Selector('#hall-form button').withExactText('Save Hall'))
  .expect(Selector('li').withText(hall+' renamed').exists).ok()
  .takeScreenshot('g3-venue-real-backend.png');
});

test('Admin uses the screen and sparse 13 by 13 grid to create a Hall layout', async t => {
 const layout = 'G3 custom layout ' + Date.now();
 const hall = 'G3 custom Hall ' + Date.now();
 const form = Selector('#create-layout-form');
 const seat = code => form.find(`button[aria-label="${code}"]`);
 const saveLayout = form.find('button').withExactText('Save layout');
 await t.navigateTo(base+'/login?returnTo=%2Fadmin%2Fvenues')
  .typeText(Selector('input[type="email"]'),'g3-browser-admin@example.test')
  .typeText(Selector('input[type="password"]'),'G3BrowserTests2026!')
  .click(Selector('button[type="submit"]'))
  .expect(form.find('button[aria-pressed]').count).eql(169)
  .expect(form.withText('Screen').exists).ok()
  .typeText('#venue-layout-name', layout)
  .expect(saveLayout.hasAttribute('disabled')).ok()
  .click(seat('A1')).click(seat('A2')).click(seat('A3')).click(seat('M13')).click(seat('A2'))
  .expect(seat('A2').getAttribute('aria-pressed')).eql('false')
  .expect(form.withText('3 of 169 seats selected').exists).ok()
  .click(saveLayout)
  .expect(Selector('#venue-hall-layout option:checked').textContent).contains(layout)
  .click('#venue-hall-cinema').click(Selector('#venue-hall-cinema option').withText('G3 locked Cinema'))
  .typeText('#venue-hall-name', hall)
  .click(Selector('#hall-form button').withExactText('Add Hall'))
  .expect(Selector('li').withText(hall).innerText).contains('3 seats');
 const data = await ClientFunction(() => fetch('/api/v1/admin/venues').then(response => response.json()))();
 const saved = data.layouts.find(item => item.name === layout);
 await t.expect(saved.positions.map(position => position.seatCode)).eql(['A1', 'A3', 'M13'])
  .expect(data.halls.find(item => item.name === hall).layoutId).eql(saved.id);
});

test('Cinema zero offsets persist and a Hall stays locked after its last Showtime is deleted',async t=>{
 await t.navigateTo(base+'/login?returnTo=%2Fadmin%2Fvenues')
  .typeText(Selector('input[type="email"]'),'g3-browser-admin@example.test')
  .typeText(Selector('input[type="password"]'),'G3BrowserTests2026!')
  .click(Selector('button[type="submit"]'))
  .expect(Selector('h1').innerText).eql('Venue management');
 await t.click(Selector('#venue-existing-hall')).click(Selector('#venue-existing-hall option').withText('G3 lifetime-locked Hall'))
  .expect(Selector('#venue-replacement-layout').hasAttribute('disabled')).ok()
  .expect(Selector('#layout-form button').withExactText('Assign layout').hasAttribute('disabled')).ok()
  .expect(Selector('#layout-form [role="status"]').innerText).contains('permanently locked');
 const cinemaRow=Selector('section').withText('Cinemas').find('li').withText('G3 locked Cinema');
 await t.click(cinemaRow.find('button').withExactText('Edit'))
  .expect(Selector('#venue-opens').value).eql('0').expect(Selector('#venue-closes').value).eql('0')
  .typeText(Selector('#venue-opens'),'45',{replace:true}).typeText(Selector('#venue-closes'),'0',{replace:true})
  .click(Selector('#cinema-form button').withExactText('Save Cinema'))
  .expect(cinemaRow.innerText).contains('45 min before / 0 min after');
 const outcome=await ClientFunction(()=>Promise.all([
  fetch('/api/v1/admin/venues').then(r=>r.json()),fetch('/api/v1/identity/csrf').then(r=>r.json()),
 ]).then(([data,csrf])=>{
  const hall=data.halls.find(h=>h.name==='G3 lifetime-locked Hall');
  return fetch(`/api/v1/admin/halls/${hall.id}/layout`,{method:'PUT',headers:{'Content-Type':'application/json','X-CSRF-TOKEN':csrf.token},body:JSON.stringify({cinemaId:hall.cinemaId,layoutId:'ffffffff-ffff-ffff-ffff-ffffffffffff'})})
   .then(response=>({status:response.status,seats:hall.seatCount,locked:Boolean(hall.layoutLockedAt)}));
 }))();
 await t.expect(outcome.status).eql(409).expect(outcome.seats).eql(2).expect(outcome.locked).ok();
 // Restore this test's Cinema to its explicit zero window for repeatable runs.
 await t.click(cinemaRow.find('button').withExactText('Edit')).typeText(Selector('#venue-opens'),'0',{replace:true})
  .click(Selector('#cinema-form button').withExactText('Save Cinema'))
  .expect(cinemaRow.innerText).contains('0 min before / 0 min after');
});
