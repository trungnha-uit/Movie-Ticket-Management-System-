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
