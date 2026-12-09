# Ändringslogg

Alla märkbara ändringar i Tandem. Avsnittet för en version blir texten i dess GitHub Release
(`release.yml` kräver ett avsnitt för versionen, se [docs/RELEASE.md](docs/RELEASE.md)).
Rubriken är `## [X.Y.Z] – ÅÅÅÅ-MM-DD`.

## [Unreleased]

## [0.11.0] – 2026-12-09

Inköpslistan per recept, utskrift och PDF, widgeten Veckans matsedel, en sida för väntande
ändringar, fördelning av ingredienserna på stegen och mängden i stegets text.

**Inköpslistan per recept**

- I inköpslistans meny kan du välja **Visa per recept**. Då får varje recept eller måltid på listan
  ett eget kort med receptets namn, dagen i matsedeln (om måltiden är planerad) och antal portioner.
  Varor du har lagt till själv står under **Övrigt**.
- Samma vara slås inte ihop mellan olika recept, så du ser vad varje recept behöver. Varorna står i
  butikens ordning och visar sin avdelning. Bocka av fungerar som vanligt.
- Valet sparas per konto. **Visa per avdelning** tar tillbaka den vanliga listan.

**Skriv ut eller spara som PDF**

- Receptets meny har **Skriv ut eller spara som PDF**. Telefonens utskriftsdialog öppnas med A4
  förvalt, och där väljer du en skrivare eller **Spara som PDF**.
- Utskriften visar receptet som du ser det: portionerna, enheterna och formen du har valt, med
  mängderna skrivna som i appen (till exempel ¾ msk). Den har titel, portioner, tider, ingredienser
  med rubriker, numrerade steg med stegets egna ingredienser och anteckningarna, och receptets bild
  om den redan finns i telefonen.
- Det fungerar utan nät, i demoläget och för gäster.

**Widgeten Veckans matsedel**

- En ny widget på hemskärmen visar matsedeln för de kommande sju dagarna, med i dag först. Varje dag
  har sina måltider med måltidstyp och recept (eller anteckningen om måltiden saknar recept).
- Tryck på en måltid för att öppna receptet. Tryck på en dag för att öppna Veckan på den dagen.
- Är widgeten liten visas i dag och i morgon, gör du den större visas hela veckan. Den fungerar utan
  nät och uppdateras när matsedeln synkas och vid midnatt.

**Väntande ändringar**

- **Mer → Väntande ändringar** (med antal) visar allt som ännu inte har skickats till Tandoor: vad
  ändringen gäller ("Inköpslistan: Bockade av Mjölk", "Receptändringar: Ändrade Lasagne"), när du gjorde den och
  läget: **Väntar** (med tiden för nästa försök), **Skickas**, **Behöver åtgärd** (med orsaken) eller
  **Konflikt** (servern hann ändra först; öppna receptet eller veckan för att lösa den).
- **Synka nu** försöker direkt. **Försök igen** finns per ändring och för alla som har stoppats.
  **Släng** och **Släng alla** frågar först och visar vilka ändringar som hänger på den du slänger
  (till exempel en vara som lagts till på en lista som ännu inte finns på servern).
- Banderollen säger till när en ändring har stoppats, med **Visa**. Loggar du ut eller tar bort
  ett konto med osända ändringar får du veta hur många som försvinner innan du väljer **Logga ut
  ändå**.

**Fördela ingredienserna på stegen**

- Ett recept som har importerats med alla ingredienser i första steget visar dem alla på kokläges
  första sida. I receptredigeraren föreslår Tandem nu att varje ingrediens flyttas till det första
  steg vars text nämner den ("Stek champinjonerna och löken i smöret" får champinjoner och smör).
- **Visa förslag** öppnar en lista per steg där du kan kryssa ur det som ska stå kvar, och
  **Flytta** gör ändringen i formuläret. **Ångra** tar tillbaka den, och inget sparas förrän du
  sparar receptet. Knappen **Fördela ingredienserna på stegen** finns ovanför stegen när det finns
  något att flytta.
- Matchningen sker i telefonen, utan nät och utan AI. Den känner igen böjda former ("löken",
  "morötterna", "smöret", "grädden") och sammansättningar ("rödlöken", "vispgrädde"), men inte
  ord som bara liknar ("saltad" för salt, "grädda" för grädde). Rubriker och steg som använder
  Tandoors mallar för ingredienser flyttas inte. Gäster ser inget förslag.

**Mängden i steget**

- När ett steg nämner en ingrediens står mängden efter ordet: "Stek champinjonerna (250 g) och
  löken (1 st) i smöret (1 msk)". Mängderna följer portionerna, formen och talformatet du har
  valt, och visas i receptet, i tabellen, i kokläget och i utskriften, även när ingrediensen står
  i ett annat steg (som i ett importerat recept med allt i första steget).
- Ingen mängd läggs till där texten redan har en ("Tillsätt 2 dl grädde"), där flera ingredienser
  med olika mängder passar (smör till degen och till stekningen), i länkar eller för ingredienser
  utan mängd. En parentes efter ordet får mängden först: "smöret (1 msk, rumsvarmt)".
- Det sker i telefonen med samma matchning som Fördela ingredienserna. Receptet på servern ändras
  inte.

## [0.10.0] – 2026-12-08

Receptet som tabell, stöd för Tandoor upp till 2.7.9 och en utkorg som inte fastnar på ett
serverfel. Det här är den första versionen som släpps sedan 0.6.0, så den innehåller också allt i
0.7.0 "I köket", 0.8.0 "På språng" och 0.9.0 "Till hands" (se
[CHANGELOG.md](https://github.com/Demacish/tandem/blob/main/CHANGELOG.md)).

**Receptet som tabell**

- Under "Gör så här" kan du välja **Tabell** i stället för **Lista**. Ingredienserna står då i en
  kolumn till vänster, och varje steg är en ruta till höger som sträcker sig över ingredienserna
  steget arbetar med (som på Cooking for Engineers). Läs från vänster till höger. På telefonen rullar
  tabellen i sidled, och på surfplattan breddas stegen så att tabellen fyller rutan.
- **Bygger på:** i redigeraren väljer du för varje steg vilka tidigare steg det fortsätter med.
  **Föregående steg** gäller tills du väljer något annat, och då blir tabellen en trappa där varje
  steg täcker allt ovanför. **Inget tidigare steg** startar något nytt vid sidan av, till exempel en
  sås. Med numrerade steg väljer du exakt vilka steg som ingår. Steg som görs parallellt hamnar i
  samma kolumn, och steget som förenar dem täcker alla. Valen följer med när du flyttar eller tar
  bort steg.
- Valet sparas i Tandoor som en kommentar sist i stegets text (`<!-- tandem:bygger-på=1,2 -->`).
  Tandoors webb visar inte kommentaren när receptet visas, men den syns i Tandoors egen redigerare.
  Flyttar du steg på webben kan valen behöva ses över i Tandem.
- Steg som inte har någon ingrediens, till exempel att sätta på ugnen, står under "Först" ovanför
  tabellen.
- Tryck på en ingrediens i tabellen för att bocka av den, precis som i listan. Valet mellan lista och
  tabell gäller receptet du har öppet.
- TalkBack: fältet **Ny ingrediens** säger nu vilket steg det hör till ("Ny ingrediens i steg 3"),
  och varje val under **Bygger på** säger vilket steg valet gäller.

**Tandoor 2.7.3**

- Tandem klarar ändringarna i Tandoors säkerhetsrelease 2.7.3: "Vill laga"-boken skickar sitt
  sparade filter på det nya sättet (och fungerar som förut med äldre versioner), och om Tandoor
  nekar ett nytt livsmedel för att kontot har blivit gäst står ändringen som nekad, rollen läses om
  och resten av ändringarna väntar, i stället för att skickas en efter en.
- Felet i Tandoor 2.7.3 där ett recept inte går att lägga på inköpslistan från Tandoors API berör
  inte Tandem, som lägger på receptets varor på sitt eget sätt.
- Tandoor 2.7.3 räknas nu som testad: ändringar skickas som vanligt i stället för att vänta i
  säkert läge.

**Tandoor 2.7.4–2.7.9**

- Tandoor 2.7.5 till 2.7.9 räknas nu som testade, så ändringar skickas som vanligt i stället för
  att vänta i säkert läge. 2.7.4 räknas inte som testad: den versionen kraschar på vissa ändringar
  (till exempel en ingrediens utan enhet) och rättades i 2.7.5, så där väntar ändringarna i säkert
  läge tills servern uppdateras.
- Med Tandoor 2.7.9 gick det inte att lägga till förvaringsplatser i skafferiet: Tandoor läser nu
  hushållet bara från ett eget fält, som Tandem nu skickar (äldre versioner fungerar som förut).
- Från 2.7.9 kan bara ägaren lägga till recept i en delad receptbok. Tandem skriver bara till dina
  egna böcker och berörs inte.

**Utkorgen och säkert läge**

- Om Tandoor svarar med ett serverfel (500) på en ändring väntar bara den ändringen och det som
  bygger på den, till exempel en ändring av samma vara eller av något som skapas i den. Andra
  ändringar skickas som vanligt. Ändringen försöks igen efter 1 minut, sedan 4, 16 och 64 minuter
  och så vidare upp till var sjätte timme. Efter sex försök nekas den, men bara om andra ändringar
  har gått fram under tiden, så att ett serverfel som drabbar allt inte stoppar något för gott. En
  nekad ändring försvinner inte: den står kvar i telefonen, syns som nekad (serverfel) under Mer →
  Diagnostik och följer med när du exporterar ändringarna under Mer → Konton och servrar. När servern
  är nere (502–504) väntar allt som förut.
- **Skicka ändå:** kör Tandem i säkert läge mot en otestad Tandoor-version inom det stödda
  intervallet kan du nu välja att skicka ändringarna ändå, på sidan som förklarar säkert läge.
  Tandem visar risken och frågar en gång till innan något skickas, med **Behåll säkert läge** som
  det rekommenderade valet. Valet gäller bara kontot och den Tandoor-versionen och upphör när
  servern byter version, och du kan när som helst gå tillbaka till säkert läge. För versioner
  utanför intervallet (nyare än 2.7 eller äldre än 2.6) går det inte att skicka ändå.

## [0.9.0] – 2026-11-15

Fas 5, tredje och sista delen: Till hands. Receptinkorgen samlar nya recept från din egen
Miniflux och importerar dem med två tryck, appen kan låsas med telefonens skärmlås, och telefonens
assistent kan lägga till på inköpslistan och läsa matsedeln. Allt är av tills du slår på det, och
appen är byggd för Android 17.

**Till hands: inkorg för recept**

- **Inkorg för recept från din egen Miniflux:** under Mer → Inställningar → Inkorg för recept anger
  du adressen till din Miniflux-server och en API-nyckel (skapas i Miniflux under Inställningar →
  API-nycklar) och väljer en eller flera kategorier. Olästa inlägg i kategorierna visas i inkorgen
  under Recept (knappen i verktygsraden, med antalet nya) och, om du vill, som "Nytt i inkorgen" på
  Idag (Anpassa Idag). Tryck på ett inlägg för att se det och på **Importera** för att öppna
  importens granskning direkt med receptet från inläggets sida: två tryck. När du går vidare från
  granskningen till redigeraren står inlägget som "Importerad" och markeras som läst i Miniflux
  (går att stänga av). "Markera som läst" tar bort ett inlägg utan import.
- Inläggen sparas i telefonen och går att läsa utan nät; inkorgen uppdateras när du öppnar den och
  några gånger om dagen när telefonen har nät, bara medan inkorgen är påslagen. Av som standard.
- Nyckeln sparas krypterad i telefonen, följer aldrig med i säkerhetskopior och skickas bara till
  din Miniflux-server. Utloggning, ett borttaget konto och "Koppla från" tar bort nyckeln, valen och
  inläggen från telefonen.
- Miniflux får ett eget skydd: en nyckel som nekas stoppar inkorgen tills du anger en ny, och fel hos
  Miniflux pausar aldrig synken med Tandoor (eller tvärtom). Stoppet och en paus som Miniflux bett om
  gäller också efter att appen eller telefonen startats om.
- Bilderna i inkorgen kommer från bloggarnas egna servrar och räknas för sig: bilder som saknas där
  pausar aldrig receptbilderna från Tandoor, och Tandoors bilder får hela sin egen takt.
- Gäster kan läsa inkorgen men inte importera. Demoläget har en liten inbyggd inkorg.

**Till hands: lås appen**

- **Lås appen med telefonens skärmlås:** under Mer → Säkerhet → Lås appen kan du kräva fingeravtryck,
  ansikte eller telefonens pinkod, mönster eller lösenord för att öppna Tandem. Av som standard. När
  du slår på låset bekräftar du skärmlåset en gång; har telefonen inget skärmlås förklarar sidan det
  och öppnar telefonens inställningar i stället.
- **Lås efter:** Direkt, 1 minut (standard), 5 eller 15 minuter i bakgrunden. Tiden räknas bara när
  appen inte syns, så kokläget och köksskärmen låses aldrig medan de är framme. En omstart av appen
  låser den alltid, och om telefonen för ett ögonblick inte kan läsa appens inställningar förblir
  appen låst tills den kan.
- Medan appen är låst syns inget av innehållet, inte heller i listan över senaste appar. Skärmbilder
  går fortfarande att ta. En notis, en länk, en delning till Tandem eller en genväg väntar bakom
  låset och öppnas när du har låst upp.
- Timrar och larm (också helskärmslarmet på telefonens låsskärm med Stopp och +1 min), notiserna,
  synken, påminnelserna och klockan fungerar som vanligt utan att du låser upp. Widgetarna och
  snabbinställningen "Handla" visar "Låst – öppna Tandem" i stället för listan och måltiderna så
  länge låset är på, och genvägarna till senast lagade recept tas bort.

**Till hands: assistenten**

- **"Lägg till mjölk på listan" med telefonens assistent:** på Android 16 och senare kan en assistent
  på telefonen (till exempel Gemini, när Google släpper in fler appar) lägga till varor på
  inköpslistan, läsa vad som är kvar att köpa, läsa matsedeln för en dag (som kvällens middag) och
  söka bland recepten och öppna ett, eller dess kokläge. Varorna tolkas precis som när du skriver dem
  under Lägg till på Handla ("2 l mjölk, bröd, 6 ägg"), sparas i telefonen direkt och skickas till
  Tandoor när det finns nät. Assistenten kan aldrig ta bort eller bocka av något.
- Av som standard: slå på **Låt assistenten använda Tandem** under Mer → Inställningar → Assistenten.
  Det assistenten läser kan skickas till assistentens egen tjänst. Som gäst kan assistenten bara läsa,
  i säkert läge tar Tandem inte emot ändringar från den, och i demoläget använder den exempeldata.
- Med **Lås appen** på får assistenten bara svar medan appen är upplåst. Under Mer → Lås appen kan du
  slå på **Tillåt assistenten när appen är låst** (av som standard).

**Android 17**

- **Byggd för Android 17 (target SDK 37):** appen följer Android 17:s nya regler. Klockappen ligger
  kvar på Android 16:s regler.
- **Server på hemnätverket:** från Android 17 frågar telefonen innan en app får nå enheter på ditt
  lokala nätverk. Finns din Tandoor hemma (t.ex. 192.168.x.x eller ett namn som slutar på .local)
  frågar Tandem om behörigheten Enheter i närheten när du ansluter, och förklarar varför. Säger du
  nej visar Tandem hur du tillåter den i Androids inställningar, och Mer → Behörigheter visar
  läget. Samma sak gäller din Miniflux för inkorgen. En server på internet behöver ingen
  behörighet.

## [0.8.0] – 2026-11-14

Fas 5, andra delen: På språng. Inköpslistan och timrarna följer med på klockan, matsedeln syns i
telefonens kalender, och telefonen kan påminna dig om listan när du kommer nära butiken. Allt är av
tills du slår på det, Tandem frågar om plats, kalender och notiser först när du väljer funktionen,
och inget kräver något extra av servern. Klockappen installeras från en dator (se nedan).

**På språng: klockan**

- **Tandem på klockan (Wear OS 5 och senare, t.ex. Galaxy Watch 4 och nyare):** inköpslistan i
  butikens ordning att bocka av på klockan, också med telefonen avstängd. Klockan får en egen nyckel
  till Tandoor (Mer → Klockan → Koppla klockan, gäller i 90 dagar och förnyas av telefonen) och
  hämtar listan själv; avbockningar utan nät väntar på klockan och skickas när den har nät (når den
  inte servern försöker den igen inom en kvart, och direkt när du öppnar appen). Telefonens
  timrar syns på klockan, och Stoppa på klockan stoppar larmet på telefonen. En ruta visar vad som
  är kvar att köpa. Klockappen installeras från en dator, se [docs/WEAR.md](docs/WEAR.md); den
  ligger som `tandem-wear-X.Y.Z.apk` i releasen. Koppla från klockan tar bort nyckeln i Tandoor.

**Matsedeln i kalendern**

- **Visa i telefonens kalender:** de kommande veckornas måltider står i en egen kalender, "Tandem –
  matsedel", på telefonen, vid måltidstypens tid eller som heldag. Den skrivs från det som finns i
  appen (också utan nät), följer ändringar i matsedeln och uppdateras minst en gång om dygnet.
  Appen frågar om tillgång till kalendern när du slår på det. Stänger du av, loggar ut eller går
  till demoläget tas kalendern bort. Finns i Veckans meny och under Mer → Inställningar.
- **Prenumerationslänk:** en adress som kalenderappar kan prenumerera på, med en egen nyckel på
  servern som bara kan läsa matsedeln (aldrig appens egen). Kopiera, dela eller öppna den i en
  kalenderapp; "Ny länk" gör den gamla ogiltig och "Stäng av" tar bort nyckeln. Alla som har länken
  kan läsa matsedeln. Inte för gäster.

**Påminnelse nära butiken**

- **Påminn mig nära butiken:** en notis när du närmar dig en av dina butiker och något står kvar på
  inköpslistan, "Du är nära Testbutiken – 7 saker på listan"; ett tryck öppnar butiksläget för den
  butiken. Högst en gång per besök (först när du lämnat butiken och minst tre timmar efter förra
  påminnelsen kan nästa komma). Slår du av platsen och sedan på igen fortsätter påminnelsen av sig
  själv. Av från början; finns under Mer → Inställningar och i butiksvalet på Handla.
- **Butikens plats:** stå i butiken och tryck "Jag är i butiken nu – använd min position", eller
  klistra in en geo:-länk, en kartlänk eller koordinater (decimalkomma går också). Avståndet väljer
  du mellan 100 och 500 m (200 m från början). Platserna stannar i telefonen: de skickas aldrig till
  servern och försvinner med kontot.
- **Behörigheter i sammanhanget:** exakt plats när du sparar din position eller slår på
  påminnelsen, sedan "Tillåt alltid" (Tandem förklarar först varför, sedan öppnar Android
  inställningarna) och notiser. Ingen ständig platsspårning: telefonens geofences (Google
  Play-tjänster) märker när du kommer nära. Utan Google Play-tjänster finns valet inte, och sidan
  säger varför. Aldrig i demoläget; gäster kan använda den.

**Konton**

- **Utloggning tar med sig nycklarna Tandem skapat:** loggar du ut, eller tar bort ett konto under
  Konton och servrar, tas klockans nyckel och kalenderlänkens nyckel bort i Tandoor direkt (med nät),
  också när du väljer att behålla appens egen nyckel. Utan nät tar klockan bort sin nyckel nästa gång
  telefonen når den; kalenderlänkens nyckel gäller då tills den går ut eller tas bort i Tandoor.

**Rättat**

- En rad "Påminn:" som du skriver direkt i måltidens anteckning skrivs inte längre över av texten i
  "Påminn kvällen innan", och måltidens påminnelserad står kvar där den stod när du ändrar
  anteckningen (i stället för att flyttas sist).
- Ett recept med en form större än 200 (till exempel 240 mm) går nu att skala ett steg i taget,
  239 och tillbaka till 240, i stället för att hoppa till 200 och fastna där.

**Rättat efter enhetstestet**

- Två snabba tryck på Nästa, eller två tryck på volymknappen med handsfree på, går nu två steg
  framåt. Förut tappades ett steg om trycken kom tätare än ungefär en halv sekund.
- En timer som ringer står nu överst i kokläget med Stopp synligt, ovanför varningarna om larmet.
  Medan den ringer är varningarna en rad; tryck på raden för att läsa hela. En klar timer står
  efter de som går, och steget behåller sin plats också med två recept och handsfree på en liten
  telefon.
- Knapparna längst ned i kokläget bryter aldrig ett ord ("Före gåe…"): finns det inte plats för
  texten visas bara pilen, och skärmläsaren säger fortfarande "Föregående".
- Röststyrning på engelska avvisades av telefonen eftersom språket saknade land. Nu får språket
  alltid ett land, telefonens eget när språket talas där (annars till exempel amerikansk engelska).
- När telefonen kan hämta språket för röststyrningen står det nu "Röststyrning på engelska behöver
  hämtas" med knappen **Hämta**, och kokläget börjar lyssna själv när språket är hämtat. Kan
  telefonen inte språket slutar kokläget försöka direkt, så igenkännaren piper inte om och om igen.
- Kan telefonen inte känna igen svenska på egen hand säger kokläget det och erbjuder engelska
  kommandon ("next", "back", "repeat") som telefonen känner igen själv. Den nya inställningen
  **Använd telefonens taltjänst** (av från början, i kokläget under Handsfree och under Mer →
  Kokläge och timers) lyssnar i stället på svenska med telefonens vanliga taltjänst, till exempel
  Googles; utan nedladdat språkpaket kan talet då skickas över internet till den tjänsten.
- Är medievolymen avstängd när stegen läses upp visar kokläget det med knappen **Höj volymen**,
  eftersom volymknapparna byter steg när handsfree är på.
- "Handla för veckan" lade kvällens måltid på listan en gång till om du redan hade lagt den där från
  Idag. Nu hör varorna från Idag till måltiden, och den står som "redan på listan". Ett recept som
  ligger på listan utan måltid (lagt dit från receptet eller kokläget) räknas också, för en måltid
  med samma recept.
- Första gången demoläget startades var "Kan laga nu" tomt och "Går ut snart" visade "Inget recept"
  tills appen startades om. Nu räknas de om så fort exempeldatan är på plats. Med ett riktigt konto
  lyfts recepten med varor som snart går ut direkt när skafferiet har lästs första gången, i stället
  för efter en minut.
- Har du ställt notistypen "Timers (larm)" på Tyst och sedan tillbaka på Larm kommer ljudet
  tillbaka, men på Samsung tänds inte skärmen och larmet visas inte över andra appar förrän
  "Visa som popup-fönster" också är på. Kokläget, Mer → Kokläge och timers och Behörigheter säger
  nu det, och knappen öppnar inställningarna för just den notistypen.
- Ett larm som ringer medan du använder telefonen ligger nu för sig självt överst bland notiserna
  med "+1 min" och "Stopp" synliga, i stället för hopfällt i en grupp med Tandems andra notiser
  (förut krävdes tre tryck). Visar telefonen popup-notiser bara några sekunder kan du välja
  "Detaljerad" under Inställningar → Aviseringar → Popup-stil; Behörigheter berättar det.
- Larmskärmen på låsskärmen är mörk hela vägen ned, också med appens ljusa tema: förut låg ett
  ljust navigeringsfält under den.
- Mer → Behörigheter visar nu också mikrofonen (röstkommandon), kalendern (matsedeln i telefonens
  kalender) och platsen (påminnelsen nära butiken), med vad som är tillåtet, varför Tandem behöver
  det och en knapp till Androids inställningar. För platsen står det om den är exakt och tillåten
  hela tiden, som påminnelsen behöver. Den gamla texten "Ingen position" är borta: platsen används
  bara av påminnelsen nära butiken när du slår på den, och Tandem skickar den aldrig någonstans.
- Skärmläsaren säger "Stäng arket" om ytan bakom ett ark (förut "Stäng kalkylarket") och
  "Meddelande" när ett kort besked visas längst ned (förut "Varning").
- Med största text och skärmzoom bryts inga ord längre mitt i: i receptet hamnar "Tryck för att
  bocka av" under rubriken "Ingredienser" (förut en bokstav per rad), plus och minus under
  "4 portioner", och en mängd under ingrediensen när båda inte ryms. I receptlistan står namn,
  nyckelord och tid under bilden, och namnen i rutnätet och på Idag får fler rader i stället för
  att kapas. På Idag hamnar "Synka nu" och "Alla recept" under texten, och korten i karusellerna
  blir bredare. Samma regel gäller Handla för veckan, Planera måltid, inköpsarket, Synk och lagring
  och Mer.
- Söker du utan nät står antalet träffar ("3 recept") kvar på en rad, och "Offline: söker bland
  recepten på enheten" hamnar under det i stället för att trycka ihop antalet till en bokstav per
  rad.
- Kokläget i liggande läge på en telefon ger nu steget nästan hela höjden: rubriken är en smal rad,
  och ringande timrar med Stopp, handsfree, de andra timrarna och knapparna Föregående och Nästa
  står i en kolumn bredvid. Förut syntes bara en halv rad av steget. Surfplattor har kvar sina två
  delar.
- I liggande läge på en telefon syns nu alla fem flikar, också Mer, i sidomenyn. Får etiketterna
  inte plats visas bara den valda flikens etikett eller bara ikonerna, och skärmläsaren säger
  fortfarande flikens namn. Med största text bryts flikarnas namn aldrig mitt i ordet ("Rece/pt"):
  får de inte plats visas bara ikonerna.
- Receptets namn överst i kokläget bryts bara mellan ord. Med stor text på en smal telefon flyttar
  Mindre text, Större text och Laga ett recept till in under en knapp med tre punkter.
- En timers namn bryts inte längre mitt i ordet i en smal kolumn, och en ringande timer har Stopp
  överst när texten inte får plats bredvid knapparna.
- I "Justera tiden" säger skärmläsaren inte längre "0 s kortare" när tiden redan är den kortaste:
  knappen heter då "Kortare" och går inte att trycka på.
- "Offline" uppe till höger och raden "Offline: visar det som sparats i enheten" på Idag stod kvar
  i flera minuter efter att nätet kommit tillbaka. Nu försvinner de inom några sekunder, så fort
  servern svarar: Tandem kontrollerar servern en gång när nätet är tillbaka, och varje lyckad
  synk räknas. Ett recept som öppnades utan nät fylls i av sig självt, och en sökning som inte
  nådde servern söker där igen.
- En måltidstyp som skapas under Planera måltid förblir vald också när den har skickats till
  servern. Förut föll valet bort, särskilt på en server utan måltidstyper, och "Lägg till i
  matsedeln" verkade inte göra något. Saknas något när du sparar står det nu ovanför knappen,
  sidan rullar till fältet som saknas och skärmläsaren läser upp det.
- Diagnostik visade "Inte mätt än" för starttiden hur många gånger appen än startades. Nu mäts
  varje kallstart (från att appen startas tills Idag eller receptlistan visar innehåll).
- En timer från demoläget kunde synas i kokläget efter inloggning med ett riktigt konto. Nu tas
  demolägets timrar bort, med sina larm och notiser, när demoläget lämnas.
- Idag sa att raderna fylls "efter första synkningen" också när synken redan var klar. Efter
  synken står det nu vad som fyller raderna. Raden Nya visar de senast tillagda recepten på servern,
  nyast först, också när inget har lagts till den senaste veckan (förut var den tom).
- Rubriken på en rad på Idag, till exempel "Dina nedladdningar", får hela bredden: "Alla recept"
  hamnar under rubriken när de inte ryms på en rad bredvid varandra. Under Planera måltid hamnar
  "Byt recept" på samma sätt under receptets namn, så att namnet inte kapas.
- Rullar du sökresultaten under Recept medan du skriver i sökfältet försvinner tangentbordet, så
  att du inte skriver i ett fält du inte ser.
- Med största text på en smal telefon kapas inte längre knappen på Planera måltid ("Lägg till i
  matsedeln (lörd…"): den visar då "Lägg till i matsedeln" utan dagen, som redan står i formuläret,
  och TalkBack läser fortfarande dagen.
- Stänger du av "Visa i telefonens kalender" medan kalendern skrivs om i bakgrunden ligger den inte
  längre kvar: valet sparas och kalendern tas bort i samma steg.

**Kvar till senare**

- Klockan, kalendern och påminnelsen nära butiken är prövade i CI men ännu inte på en riktig klocka,
  i Samsungs och Googles kalendrar eller i en riktig butik (batteriet under en dag).
- Inkorg för recept från RSS, App Functions, biometriskt lås, target SDK 37 och två recept sida vid
  sida i kokläget kommer i senare versioner.

## [0.7.0] – 2026-11-13

Fas 5, första delen: I köket. Kokläget går att styra utan att röra skärmen, surfplattan kan stå
som köksskärm på bänken, ett recept skalas efter formen du har, samma vara i olika enheter står på
en rad i inköpslistan, och en rad i måltidens anteckning ger en påminnelse kvällen innan. Handsfree,
rutnätet och påminnelserna är av tills du slår på dem. Inget av det kräver något extra av servern,
och allt fungerar utan nät.

**Laga i köket**

- **Handsfree i kokläget:** knappen bredvid Föregående och Nästa slår på handsfree. Då byter
  volymknapparna steg (ned = nästa, upp = föregående) medan kokläget visas, men aldrig medan en
  timer ringer. Med röstkommandon på säger du "nästa", "tillbaka" eller "upprepa" (också "nästa
  steg", "gå tillbaka", "säg igen"; "next", "back" och "repeat" på engelska). Taligenkänningen sker i
  telefonen och ljudet skickas aldrig någonstans; saknar telefonen igenkänning för språket säger
  appen det, och volymknapparna fungerar ändå. Mikrofonen frågas om när du slår på rösten och är
  bara på medan kokläget syns. Telefonen kan också läsa upp varje nytt steg. Allt är av tills du
  slår på det, och valet sparas. Samma val finns i Inställningar → Kokläge och timers.
- **Köksskärm:** ett mörkt läge för surfplattan på bänken (fungerar också på telefonen): klockan
  stort, dagens måltider med "Laga" som öppnar kokläget med planerade portioner, morgondagens,
  och timrarna som stora kort. Skärmen hålls på medan den visas. Öppnas från Idag (med text på
  surfplattan) och under Mer.
- **Pannstorlek:** ett recept som bakas i rund form (formens storlek i Tandoor) kan skalas till en
  annan form i receptet och i kokläget, efter ytan som på Tandoors webb (24 → 20 cm ≈ 0,69),
  ovanpå portionerna. Det står tydligt: "Skalat för 20 cm form (× 0,69)".
- **Inköpslistan i den form du valt:** "Lägg på inköpslistan" från receptet eller kokläget lägger nu
  på mängderna för formen du har valt, som Tandoors webb (portionerna × formens faktor, 24 → 20 cm
  ≈ 0,69). Arket säger "Skalat för 20 cm form (× 0,69)", och portionerna i arket ändrar du som förut.
  Från Idag och Kan laga nu gäller receptets egen form.

**Handla**

- **Samma vara på en rad:** står samma vara på listan i flera enheter, till exempel "3 dl grädde"
  från ett recept och "200 g grädde" från ett annat, visas den som en rad ("5 dl grädde"). Appen
  räknar om med omräkningarna och basenheterna i din Tandoor, också utan nät. Det som inte går att
  räkna om står kvar på samma rad ("5 dl + 1 st"). Att bocka av raden bockar av alla dess rader i
  Tandoor, och "Ångra" tar tillbaka alla. Lång tryckning visar raderna var för sig så att du kan ändra
  en av dem. På webben och för andra står raderna kvar som de är.
- **Rutnät med stora rutor:** visa listan som stora rutor i stället för rader (listans meny, "Visa som
  rutnät"). Rutorna står i butikens ordning, tryck bockar av och lång tryckning öppnar Ändra. Valet
  sparas för varje konto.

**Planera**

- **Påminnelse kvällen innan:** skriv "Påminn: Tina ut kycklingen" i en måltids anteckning, eller
  fyll i "Påminn kvällen innan" när du planerar måltiden, så kommer en notis kvällen innan ("Tina ut
  kycklingen – Middag i morgon: Kycklinggryta"). Tryck öppnar Veckan på den dagen. På engelska går
  det lika bra att skriva "Remind:". Raden står i anteckningen, så den syns också på webben. Slås på
  i Inställningar → Synk och lagring, med den tid du vill (19.00 om du inte väljer något). Fungerar
  utan nät, en gång per måltid och kväll; flyttas eller tas måltiden bort försvinner notisen. Aldrig
  för gäster eller i demoläget.
- **Morgonnotisen när något går ut kommer när du vill:** välj tiden i Inställningar → Synk och
  lagring (08.00 som förut om du inte väljer något).

**Rättat**

- Efter omställningen till eller från sommartid kunde morgonnotisen om det som går ut komma klockan
  7 eller 9 tills den slogs av och på. Nu planeras varje påminnelse efter klockan i telefonens
  tidszon, också när du reser.

**Kvar till senare**

- Två recept sida vid sida på en riktigt bred skärm: kokläget har flikar på alla bredder, och
  köksskärmen visar timrarna från båda recepten.
- "3 dl + 200 ml" blir en rad i ml bara om din Tandoor har en omräkning för dl (Tandoors egen
  tabell saknar dl).
- Röstkommandona i ett kök med fläkten på och köksskärmen tre timmar i sträck är prövade i CI men
  ännu inte på en riktig telefon och surfplatta.
- Wear OS-appen, matsedeln i kalendern, påminnelse nära butiken och resten av Fas 5 kommer i senare
  versioner.

## [0.6.0] – 2026-11-05

Fas 4 ("Smart hushåll"): Tandem lär sig hur ni handlar och lagar. Butiken sorteras som du går,
varor som brukar ta slut föreslås, veckans middagar föreslås med ett tryck, två recept kan lagas
samtidigt och telefonen säger till när listan ändras eller något går ut. Allt räknas ut i
telefonen. Notiserna om listan och om det som går ut är av tills du slår på dem. Dessutom det som
återstod av Fas 3.

**Handla och planera**

- **Inlärd butiksordning:** butiksläget minns i vilken ordning du bockar av i varje butik. Efter
  tre turer i ungefär samma ordning (minst 80 % av kategorierna) frågar appen om den ska spara
  ordningen. Den blir butikens avdelningsordning i Tandoor för hela hushållet, så den syns på webben
  och listan sorteras så nästa gång. Går att ångra. Lämnar du butiksläget och kommer tillbaka under
  samma besök räknas det som samma tur.
- **Dags igen?** Varor du brukar köpa med jämna mellanrum föreslås i "Lägg till" när det är dags
  igen, räknat på listans egen historik i telefonen (också det som Tandoor inte längre visar).
- **Föreslå veckans matsedel:** ett kort i Veckan föreslår ett recept för varje dag som saknar
  en middag (eller den måltid du väljer), utifrån vad ni lagar ofta och inte lagat nyligen. Välj
  nyckelord som "Vardag" eller "Snabbt", så har förslagen dem; samma recept kommer aldrig två
  gånger. Recept som använder det som snart går ut hemma kommer först ("Använder 2 råvaror som går
  ut snart"). Byt ut eller hoppa över en dag, slumpa om, och lägg in dem i veckan med ett tryck
  (går att ångra); de syns på webben som vanliga måltider.

**Laga**

- **Två recept samtidigt i kokläget:** "Laga ett recept till" (+) i kokläget öppnar ett recept
  till. Flikar högst upp växlar mellan dem, och vart och ett minns sitt steg, sina portioner och
  sitt "Klart!". Timrarna från båda syns i båda, med receptets namn (även i notiserna och larmet
  på låsskärmen), och alla ringer. Trycker du "Laga" på ett recept, också i Kan laga nu, medan ett
  annat recepts timer går öppnas båda. ✕ stänger det recept som visas, och kokläget fortsätter med
  det andra.

**Notiser**

- **Notis när någon ändrar listan:** slå på under Synk och lagring, så säger telefonen till när
  bakgrundssynken ser att någon annan i hushållet lagt till, bockat av eller tagit bort varor.
  Bara när Tandem inte är på skärmen; tryck på notisen öppnar listan. Ingen extra tjänst behövs.
- **Notis när något går ut:** Hemma frågar om du vill bli påmind när något har ett utgångsdatum
  (eller slå på under Synk och lagring). På morgonen säger telefonen till om det som går ut i dag
  eller i morgon, till exempel "Grädde går ut i morgon – 3 recept", i en enda notis och aldrig två
  gånger samma dag för samma vara. Fungerar utan nät; tryck öppnar Kan laga nu med recepten som
  använder upp det först. Notisen har kanalen "Måltidspåminnelser" i systemets inställningar.
- **Snabb push (experimentell, valfri, kräver en egen tjänst):** Tandem fungerar precis som förut
  utan den. Under Synk och lagring → Snabb push kan appen kopplas till en liten push-tjänst som
  hushållet kör själv (en container, se docs/PUSH.md). Tjänsten kontrollerar inköpslistan var
  30–60:e sekund och väcker telefonen via en UnifiedPush-app som ntfy, så en vara som någon lägger
  till syns som notis inom en minut även när appen är stängd. Väckningen innehåller inget om
  listan. Inte för gäster eller demoläget. Slår du på snabb push slås också "Notis när någon
  ändrar listan" på, och den står kvar om du stänger av snabb push. Tjänstens image publiceras med
  versionstaggen, för linux/amd64 och linux/arm64, och docs/PUSH.md går igenom driften steg för steg.
- **Notis när en AI-import är klar:** lämnar du appen medan Tandoors AI läser ett foto, en PDF eller
  en text säger en notis till när receptet väntar på granskning, eller om det inte gick. Den här
  notisen är på när Tandem får visa notiser, och du stänger av den med kanalen "Import klar" i
  systemets inställningar. När svaret har kommit finns det kvar även om telefonen stänger Tandem,
  så importen behöver inte göras om: notisen eller Importera recept tar dig till granskningen. Det
  försvinner när du öppnat receptet, kastat det eller bytt konto.
- Byter du konto eller loggar ut försvinner notiserna om det kontots lista och skafferi, och
  snabb push släpps hos UnifiedPush-appen och, om tjänsten går att nå, hos tjänsten.

**Importera och redigera**

- **Fota recept:** i Importera recept kan du fotografera en kokbokssida, ett kort eller en
  utskrift (eller välja en bild). Texten läses i telefonen, utan AI-tjänst och utan att något
  skickas någonstans, och hamnar i Importera recept. Där gör "Hämta receptet" den till ett utkast
  som du granskar och öppnar i redigeraren innan receptet sparas. Ett långt recept kan vara flera
  foton.
- **Sidor som stänger ute servern:** kan er Tandoor inte öppna en delad länk läser Tandem sidan
  i appen i stället ("Läser sidan…", går att avbryta) och skickar den till Tandoor. Ingen AI
  används. Ber sidan dig bekräfta något gör du det direkt i vyn och läser sidan igen.
- **Fördela ingredienserna på stegen:** efter en import kan utrymmets AI flytta varje
  ingrediens till steget där den används (ett AI-anrop till, det står vid knappen). Går att
  ångra; tappar AI:n steg eller ingredienser behålls receptet som det var.
- **Ta bort bilden** i receptredigeraren tar bort receptets bild i Tandoor när du sparar.
- **Redigeraren har nu det som saknades från webben:** välj om ett steg ska visa sitt namn som
  rubrik och sina ingredienser, om receptet är privat, vilket recept ett steg använder som delrecept
  (appen föreslår aldrig receptet självt eller ett som redan använder det) och vilken fil steget har.
  Receptets egna näringsvärden per portion skrivs in för utrymmets egenskaper. Det du inte rör
  ändras inte i Tandoor. En fil laddas upp när ändringen skickas, så det går att spara offline.
- **Ändrat på webben:** redigeraren märker nu också när någon ändrat bara ett steg eller en
  ingrediens på webben medan din ändring väntade.

**Rättat efter granskningen av 0.6.0**

- **Widgetarna:** ett tryck på en rad i inköpswidgeten bockar nu av varan också i release-bygget,
  rad efter rad, och båda widgetarna följer ändringar medan de visas. Raderna är 48 dp, gäster får
  rader utan avbockning, mängder står som i listan, "I dag" byter dag strax efter midnatt, rullar
  när det inte får plats och öppnar kokläget. Nya genvägar: Ny vara och de senast lagade recepten.
- **Veckan:** drycker föreslås aldrig som middag, recept dras in i veckan från "Vill laga" (och
  från receptsökningen bredvid rutnätet på en bred surfplatta), arket har portioner och "Fler
  nyckelord", och säger när recepten inte räcker.
- **Importera:** flera fotade sidor skickas som ett recept (ta ett foto till, ta bort sista, skicka;
  också flera bilder delade på en gång), originalet visas bredvid AI:ns tolkning, och en sida som
  inte går att ladda eller får WebView att krascha tar inte längre med sig appen.
- **Redigeraren:** frågar innan osparade ändringar försvinner, borttagna steg och rader går att
  ångra, livsmedel föreslås medan du skriver, mängder står med decimalkomma, och fälten staplas vid
  stor text. Ett steg med bara ett delrecept eller en fil försvinner inte längre när receptet sparas.
- **Kokläge:** flikarna står kvar när du byter recept, ✕ går att ångra, och i ett lågt fönster står
  flikarna i rubriken. TalkBack får höra vilket recept som visas och vilket recept en knapp gäller.
- **Handla:** "Dags igen?" följer de senaste köpen, så en ändrad rytm slår igenom efter några köp.
- **Hemma och Synk:** kortet om notiser leder till systemets inställningar när frågan inte längre
  går att ställa, och gäster ser ingen knapp för utgångsnotisen.
- **Om Tandem och introduktionen** nämner nu snabb push och sidor som öppnas från telefonen.
- **TalkBack** säger namnet på "Nytt recept", "Ny dryck" och "Ny bok". I receptredigeraren följer
  fokus och halvskriven text med ett steg eller en ingrediens som flyttas, och stannar kvar på
  raderna när en annan tas bort.

**Övrigt**

- **Dela recept:** receptets meny har "Dela länk", en Tandoor-länk som går att öppna utan att logga
  in, och "Dela som text" med ingredienser och steg så som de står på skärmen. Texten fungerar också
  offline, i demoläget och för gäster. Länken finns inte i demoläget, för gäster eller när delning
  är avstängd på servern.
- **Näringsvärden** visas i kJ eller kcal som du valt i Tandoor.
- **Anpassa Idag:** välj vilka receptkaruseller Idag visar och i vilken ordning (sparas i
  telefonen). Kan laga nu, Vill laga och Favoriter ligger kvar som de är.
- Importen pausar bakgrundssynken medan Tandoor arbetar, och snabbinställningsrutan "Handla"
  visar rätt antal direkt efter en synk.
- En kort vibration när en måltid lyfts i Veckan och när en sida lästs i Fota recept.
- **Rättat:** två telefoner som öppnade Hemma för första gången samtidigt kunde skapa Kyl, Frys
  och Skafferi två gånger. Nu behålls de äldsta och den andra telefonens varor flyttas dit.
- **Efter granskningen:** recept skapade offline följs av måltider, inköp, böcker och Klart!, ett
  recept som Tandoor nekat kan rättas och skickas igen, sidor i två spalter läses rätt, en länk utan
  recept kan tolkas med AI från den delade texten, inlärd butiksordning flyttar bara det turerna
  visar, och utgångsnotisen håller sig till 08.
- **Kvar till senare:** handskrivna recept i Fota recept, en egen tid för
  utgångsnotisen, två recept sida vid sida på riktigt breda skärmar, att dra måltider mellan
  veckor. En PDF på ett steg öppnas på webben; appen visar bara bilder.
  AI-importen och stegfördelningen är bara prövade mot en server utan AI-leverantör.

## [0.5.0] – 2026-11-03

Fas 3 ("Skapa och fånga"): recept skapas, redigeras och importeras i appen, widgets på
hemskärmen, dra och släpp i Veckan och näringsvärden i receptvyn.

- **Nytt recept och Redigera:** "Nytt recept" i Recept och "Redigera" i receptets meny öppnar en
  redigerare med namn, beskrivning, foto (kamera eller galleri), portioner, aktiv tid och
  väntetid, källa, nyckelord (befintliga föreslås, nya skapas) och steg med ingredienser (mängd,
  enhet med de enheter ni har, livsmedel, anteckning, rubrikrader, "Utan mängd"; en rad kan
  skrivas som text, "2 dl grädde, kall"). Steg och rader flyttas och tas bort; ett halvskrivet
  recept överlever att appen stängs. Allt sparas i er Tandoor som på webben och fungerar offline:
  ett nytt recept syns i listan direkt och skickas när du har nät. Ändras receptet på webben
  medan din ändring väntar skickas den inte; receptvyn säger "Ändrad på två ställen" och du
  väljer att öppna din ändring igen eller slänga den.
- **Ta bort recept** i receptets meny (bekräftas), också offline.
- **Importera recept:** dela en länk eller en text till Tandem från webbläsaren eller en annan
  app, eller tryck på länkikonen i Recept och klistra in. Er Tandoor läser sidan och appen visar
  vad den hittade (bild, steg, ingredienser, en varning om ni redan har receptet) innan det öppnas
  i redigeraren, där du granskar och sparar det som vanligt – också offline. Har er Tandoor en
  AI-tjänst kan du fotografera ett recept (en kokbokssida, ett kort) eller dela en PDF; det kostar
  hushållets AI-krediter. Bilden från källan följer med receptet.
- **Widgets på hemskärmen:** "Handla" visar inköpslistan – tryck på en rad för att bocka av den –
  och "I dag" dagens planerade måltider, med receptet ett tryck bort. De uppdateras när listan
  eller matsedeln ändras.
- **Snabbinställningsrutan "Handla"** öppnar inköpslistan och visar hur många varor som är kvar.
- **Genvägar** på appikonen (håll inne): Handla, Veckan, Importera recept, Skanna streckkod.
- **Dra och släpp i Veckan:** håll inne en måltid och dra den till en annan dag (på surfplattan
  också till en annan måltidstyp). "Flytta" i menyn finns kvar, med Ångra som förut.
- **Näringsvärden:** receptvyn visar energi, protein och de andra värdena per portion som er
  Tandoor har för receptet (egna värden, annars summerade från livsmedlen).
- Gäster kan titta men inte ändra. Diagnostik visar "Receptändringar".
- **Kvar till senare:** ta bort en bild, stegfiler, delrecept och näringsvärden ändras på webben.

## [0.4.0] – 2026-10-30

Skafferi och drycker (Fas S): Tandem vet nu vad ni har hemma och föreslår vad ni kan laga av det,
och dryckerna hänger ihop med rätterna de passar till. Allt sparas i er egen Tandoor (skafferiet,
inlärda streckkoder och drycker syns på webben och på hushållets andra telefoner) och fungerar
offline. Import av recept, receptredigering, widgets och dra och släpp kommer i Fas 3.

- **Hemma** (Mer → Hemma): skafferiet per plats (Kyl, Frys, Skafferi och egna platser) med mängd
  och bäst före-dag i färg ("går ut i morgon", "gick ut i går"). "Slut" och "−1" med ett tryck,
  flytta, ändra och ångra. En Tandoor utan platser får Kyl, Frys och Skafferi med ett tryck, och
  "Markerat som hemma" visar det som bara är markerat som hemma i Tandoor. Bara ditt hushålls
  platser visas. På surfplatta står platserna i kolumner.
- **Kan laga nu:** recepten i grupperna Har allt, Saknar 1 och Saknar 2, räknade som Tandoor gör
  (det som är markerat som hemma eller finns i skafferiet), med vad som saknas på varje recept.
  "Lägg det som saknas på listan" kryssar bara i det som saknas. Filtrera på måltidstyp, nyckelord
  och tid, eller tryck Överraska mig. På surfplatta står grupperna sida vid sida.
- **Använd upp:** recept med något som går ut inom tre dagar står först och är märkta, och Idag
  visar "Går ut snart" och "Kan laga nu" när det finns något.
- **Basvaror:** första gången föreslår Kan laga nu att du markerar salt, olja och liknande som
  hemma, annars saknas de i nästan alla recept. Listan finns också i Hemmas meny.
- **Packa upp:** när du bockat av varor i Handla erbjuder listan att lägga dem i skafferiet, med
  plats och bäst före-dag för allt på en gång eller för varje vara. Efter Klart! i kokläget kan du,
  om du vill, markera det som tog slut. Inget räknas av av sig självt.
- **Streckkod:** skanna förpackningar i en följd med kameran (en kort vibration för varje ny vara,
  lampan kan tändas) eller välj en bild i galleriet. En kod som hushållet lärt sig hittar sitt
  livsmedel direkt; en okänd slås upp i Open Food Facts med bara koden, produktnamnet föreslår ett
  av era livsmedel och koden lärs in, så att hushållets andra telefoner känner igen den. Lägg varan
  i skafferiet med plats och bäst före, eller på inköpslistan.
- **Kvitto:** fotografera kvittot (ett långt i flera foton) eller välj en bild. Texten läses i
  telefonen; summa, moms, pant, rabatter och kort- och medlemsrader tas bort, och varje vara kopplas
  till ett inlärt kvittonamn eller ett förslag. Fotot sparas inte.
- **Granskningslistan:** streckkoder, kvitton och foto av kylen hamnar i samma lista, där varje rad
  kan ändras eller hoppas över innan något sparas; det du kopplat lärs in till nästa gång.
- **Foto av kylen (experimentellt, kräver en egen nyckel):** välj Claude, Gemini eller OpenAI och
  klistra in din egen API-nyckel under Mer → Inställningar → AI (experimentellt), där du också kan
  testa och ta bort den. Fotografera kylen, frysen eller skafferiet så föreslår tjänsten vad ni har
  hemma. Första gången förklarar appen att AI:n kan missa varor eller tro att något finns som inte
  finns; allt blir förslag i granskningslistan, osäkra rader är avmarkerade och inget sparas förrän
  du har gått igenom listan. Fotot görs mindre och skickas utan plats- och kameradata bara till den
  tjänst du valt, och kostnaden dras från ditt eget konto där. Nyckeln sparas krypterad på
  telefonen, lämnar den bara i anropet till tjänsten, följer inte med i säkerhetskopior och tas
  bort med "Rensa appdata". Funktionen syns inte utan nyckel och finns inte i demoläget.
- **Drycker** (Recept → Drycker): en dryck är ett vanligt recept med nyckelordet "Dryck" och gärna
  en typ (Vin, Öl, Cider, Alkoholfritt, Drink), så den syns på webben med bild, betyg och koklogg.
  Sök och filtrera på typ, och skapa en ny dryck med namn, typ, en anteckning och ett foto; resten
  ändras på webben. En dryck utan ingredienser läggs på inköpslistan som en vara, och "Sök på
  Systembolaget" öppnar Systembolagets sök med dryckens namn (går att slå av i Dryckers meny).
- **Passar med:** receptet visar vilka drycker (och sorter som "Kraftigt rött") rätten passar
  med, och drycken vilka rätter den passar till. Koppla och ta bort från båda håll, också offline;
  kopplingen sparas som nyckelord under "Passar med" i Tandoor, så den syns på den andra telefonen
  och på webben, och ett nyckelord som någon annan lagt till under tiden finns kvar. Kvällens
  måltid i Idag och måltiderna i Veckan visar ett dryckesförslag. Drycker föreslås aldrig som
  middag.
- **Kameran** efterfrågas först när du skannar, med en förklaring, och allt kan göras med bilder
  från galleriet i stället. Gäster ser skafferiet, Kan laga nu och dryckerna men kan inte ändra
  något. Demoläget har ett skafferi, drycker och Kan laga nu utan nät.
- **Diagnostik** visar väntande ändringar i skafferiet, inlärda koder, nya drycker och kopplingar
  under egna namn, och **Licenser** listar de nya biblioteken (CameraX, ML Kit, Anthropics SDK).
- **Tandoor 2.7.2** är testad och körs som 2.7.1. Databasen uppgraderas när 0.4.0 installeras;
  allt på telefonen, också osända ändringar, finns kvar.
- **Rättat:** att lägga till ett konto medan ett annat är inloggat synkar inte längre två gånger i
  rad; varningen "Du är inte med i något hushåll" syns direkt efter inloggningen; receptets
  inköpsark i liggande läge har rubriken och portionerna på en rad så att ingredienserna får plats;
  telefonen rensar gamla anteckningar om tillfälliga id efter 30 dagar.
- **Rättat i granskningen före 0.4.0:** Packa upp erbjuder bara det som bockats av på den här
  telefonen, så att partnerns inköp inte hamnar två gånger i skafferiet; "−1" på två telefoner
  räknar av två; en plats som bytt namn på webben byts inte tillbaka; två telefoner som öppnar Hemma
  första gången får samma Kyl, Frys och Skafferi; drycker under en engelsk rot eller med bara en
  typ syns aldrig i Kan laga nu; recept med något som går ut snart lyfts även om receptet aldrig
  öppnats; en kod som en annan telefon nyss lärt sig känns igen direkt, också UPC-E-koder; den som
  inte är med i något hushåll ser inga andra hushålls skafferier; att lämna fotot av kylen avbryter
  anropet till AI-tjänsten direkt.
- **Rättat efter granskningen (skärmarna):** ML Kit skickar inga användningsdata till Google och
  startar först när en skanner öppnas; Om, Behörigheter och introduktionen nämner Open Food Facts
  och AI-tjänsten, och Behörigheter visar kameran; foto av kylen med kameran fungerar; valda bilder
  läses utan att appen hänger, och en vridning mitt i läsningen låser inte skannern; samma
  streckkod igen räknas som en förpackning till; kamerarutan och formulären går att använda med
  stor text och i liggande läge med tangentbordet uppe; Packa upp-kortet står under listan i Handla
  och har "Inte nu"; en borttagen koppling i Passar med kan ångras; dryckesförslaget syns också i
  surfplattans veckorutnät; kamerans originalfoton av nya drycker sparas inte kvar.
- **Rättat i kompletteringen före 0.4.0:** Kan laga nu räknar ett barn eller syskon i
  livsmedelsträdet som ersättning också när det bara finns i skafferiet, som Tandoor; dryckernas
  typer sorteras efter namnen på appens språk (Alcohol-free, Beer … på engelska); Ny dryck säger
  till när fotot inte går att läsa i stället för att spara utan det; "Rensa appdata" tar också bort
  kamerans originalfoton av nya drycker; dryckesförslagen i Idag och Veckan delar på ett
  dryckesindex.
  En basvara som lagts till utan nät och sedan avbockats förblir avbockad när den kopplas till sitt
  livsmedel vid nästa synk (förut markerades den alltid som hemma).
- **Större app:** textigenkänningen och streckkodsläsaren ingår i appen (de fungerar utan Googles
  tjänster och utan nät), vilket gör APK-filen ungefär 77 MB i stället för 8 MB.
- **Kvar till senare:** kvittoläsningen är bara prövad på påhittade kvitton, och hur bra den känner
  igen en butiks kvitton andra gången har inte mätts på riktiga kvitton än. Gemini och OpenAI är
  byggda efter tjänsternas dokumentation och har inte prövats mot de riktiga tjänsterna (appens
  röktest kör alla tre, mot falska tjänster). Importen av recept kommer i Fas 3.

## [0.3.0] – 2026-10-26

Handla och planera med Tandem (Fas 2, "handla & planera"): hushållets inköpslista och veckans
matsedel fungerar nu i appen, offline och mellan flera telefoner, så att Kitshn inte längre
behövs. Receptredigering, import av recept, widgets och skafferi kommer i Fas 3 och senare.

- **Handla:** inköpslistan grupperad efter butikens avdelningar (välj butik och lista), avbockade
  varor samlas hopfällda längst ned och "Köp senare" har en egen del. Bocka av med ett tryck eller
  svep, eller alla i en avdelning på en gång, och ångra direkt. Lägg till varor med fritext ("2 dl
  grädde, mjölk") och se hur de tolkas innan de läggs till, även offline; förslag och tidigare
  köpta varor ur historiken (avbockade varor som rensats eller som Tandoor inte längre visar)
  läggs till med ett tryck. Lång tryckning ändrar mängd, enhet, vara och avdelning.
  Överst står vilka andra i hushållet som delar listan ("Delad med: Anna"), också i Veckan.
  Butiksläget har stor text, stora rader och tänd skärm, och listan kan delas som text. På
  surfplatta står "Lägg till", listor och butiker i en sidopanel bredvid listan, och
  avdelningarna står i två kolumner när det finns plats.
- **Inköpslistan offline och i synk:** det du lägger till, bockar av, ändrar, flyttar mellan
  listor eller skjuter upp ("köp senare") sparas direkt på telefonen och skickas när nätet finns,
  i rätt ordning, också för en vara som skapades och bockades av utan nät. Antalet väntande
  ändringar syns. En vara som någon annan i hushållet har tagit bort under tiden släpps tyst,
  utan felanrop mot servern, även om telefonen bara var offline en kort stund. Medan listan är
  öppen syns de andras ändringar inom en halv minut (var 20:e sekund, eller Tandoors längre
  intervall; har du stängt av den automatiska synken på webben gör appen likadant). Avbockade
  varor som Tandoor inte längre visar sparas i en lokal historik.
- **Lägg på inköpslistan:** i receptet (under ingredienserna), på kokläget sista sida och på
  kvällens måltid under Idag. Arket visar ingredienserna i de portioner du valt; det du har
  hemma är inte ikryssat och märkt "Finns hemma". Välj lista, "Markera alla" eller "Bara det som
  saknas" och lägg till, också offline. Varorna visar vilket recept de kom från, och hela
  receptet tas bort från listan med ett tryck.
- **Veckan:** veckans matsedel från Tandoor, dag för dag med idag först, eller som ett
  veckorutnät på surfplatta. Planera en måltid med ett recept eller bara en titel ("Rester"),
  välj dag, måltidstyp, portioner och anteckning, och lägg ingredienserna på inköpslistan om du
  vill. Flytta en måltid till en annan dag eller måltidstyp, ändra eller ta bort den och ångra
  direkt; dagens måltid kan lagas direkt. Allt fungerar offline. Måltider hamnar på samma dag i
  appen och på webben, även nära midnatt och kring sommartidens slut. Ändrar någon annan samma
  måltid under tiden skickas bara det du ändrade, och har ni ändrat samma sak får du välja vems
  ändring som gäller.
- **Handla för veckan:** välj vilka dagar, se alla planerade måltiders ingredienser ihopslagna
  per vara och enhet och sorterade efter butikens avdelningar, med det du har hemma bortvalt.
  Lämna en måltid utanför med ett tryck. En måltid som redan finns på listan läggs aldrig till
  igen, oavsett om Tandoor själv lade dit den (inställningen att lägga till planerade måltider
  automatiskt) eller om appen gjorde det.
- **Receptböcker, favoriter och "Vill laga":** Recept-fliken har Favoriter, Vill laga och
  Böcker överst, och Mer har raden Receptböcker. Favoriter är din egen favoritbok i Tandoor,
  som skapas första gången du trycker på hjärtat och delas för läsning med de andra i
  hushållet; vyn Favoriter visar allas. "Vill laga" är en gemensam kö som alla kan fylla på. I
  receptet finns Favorit, Vill laga och Lägg i bok; bara dina egna böcker kan ändras. Kitshns
  favoritbok räknas som favoriter.
- **Idag:** kvällens måltid har "Lägg på inköpslistan" bredvid "Laga", och raderna "Vill laga"
  och "Favoriter" (hushållets favoriter) står före de andra karusellerna. Är inget planerat leder
  "Planera veckan" till Veckan.
- **Gästläge:** är du gäst i hushållets Tandoor är appen skrivskyddad: recept, matsedel,
  inköpslista och kokläge fungerar, men inga ändringar sparas eller skickas, och en banderoll
  förklarar vad en gäst kan göra.
- **Efter granskningen:** surfplatta stående visar också två kolumner och veckorutnätet; rader på
  64 dp; flytta en vara mellan listor; "Planera" i receptet och Vill laga/Favoriter när du väljer
  recept; lång tryckning flyttar en måltid; "Ångra" när ett recept tas bort från listan eller ur
  en bok; en måltid med varor på listan frågar först och "Ångra" lägger tillbaka varorna; andras
  ändringar tar aldrig bort din "Ångra"; Köpt nyligen fylls när du rensar.
- **Konton och servrar:** spara flera Tandoor-konton (även på olika servrar) och byt mellan dem
  under Mer → Konton och servrar; ett konto i taget är aktivt, och varje konto behåller sina
  recept, sin lista och sina osända ändringar på telefonen. Har ett konto ändringar som inte
  skickats visas antalet innan det tas bort, och de kan exporteras först. Kontokortet under Mer
  visar hushållets namn och din roll.
- **Synken skyddar servern och visar vad som väntar:** efter fem "finns inte" eller "nekad" från
  servern på kort tid pausar synken en stund i stället för att fortsätta skicka. Mer → Diagnostik
  visar om synken är blockerad och till när, och hur många ändringar som väntar eller nekats per
  slag med det senaste felet.
- **Demoläget** har en exempellista med två butiker, en veckomatsedel och receptböcker.
- **Uppdateringen:** databasen uppgraderas till version 4 när appen uppdateras; inget som redan
  är sparat ändras, och ändringar som väntar sedan 0.2.0 skickas som vanligt.
- **Säkrare synk (granskningen före 0.3.0):** en ändring som aldrig kan skickas stoppar inte
  längre resten av kön, en vara eller måltid vars svar gick förlorat läggs inte till två gånger,
  att ta bort en måltid tar bort dess varor på listan, ändringar av andra i hushållet skrivs inte
  över utan att du får välja, "Rensa" tar bara bort den visade listans avbockade varor, och en
  gäst skickas aldrig tillbaka till inloggningen av en nekad ändring. Handla, Veckan och Mer
  varnar när kontot inte ligger i något hushåll (då delas varken listan eller matsedeln), och
  Mer → Synk och lagring visar Tandoor-kontots inköpsinställningar, bland annat att avbockade
  varor kan bli "finns hemma" för hela hushållet.
- **Release-röktest:** varje version provar nu också inköpslistan och matsedeln i
  release-bygget på en Android-emulator: partnerns avbockning syns inom 30 sekunder, 20
  ändringar gjorda utan nät hamnar rätt på servern, 15 rader som någon annan raderade medan
  telefonen var offline släpps utan ett enda felanrop, måltider hamnar på rätt dag åt båda
  hållen och "Handla för veckan" ger inga dubbla rader. Dessutom läggs ett recept på listan,
  en måltid flyttas med flyttarket, och ett andra Tandoor-konto läggs till och byts till och
  från: varje konto visar sin egen lista, och en ändring gjord utan nät skickas bara till rätt
  server.

Saknas fortfarande: dra och släpp i matsedeln, en anteckning per vara på listan (Tandoor har
inget sådant fält), notiser när någon annan ändrar listan och att ta bort receptet från en
planerad måltid (byt recept eller ta bort måltiden).
Inte heller med: Tandoor-kontots inköpsinställningar (bland annat att avbockade varor blir
"finns hemma") ändras fortfarande på webben; "Finns redan hemma?" i inköpsarken förklarar dem.
"Rensa" och att ta bort en måltid från dess egen sida har nu "Ångra" som resten av listan och
veckan, och Synk och lagring visar den uppdateringstakt listan faktiskt har (också serverns
minsta intervall). I receptets inköpsark står "Lägg till n varor" fast under raderna, så
knappen syns utan att man rullar förbi alla ingredienser.

## [0.2.0] – 2026-10-24

Laga mat med Tandem (Fas 1b, "laga"): kokläge steg för steg, timers som larmar även med låst
skärm och utan nät, och "Klart!" som skriver i Tandoors koklogg. Inköpslista och matsedel
(flikarna Veckan och Handla) kommer i Fas 2.

- **Timers (grunden för kokläget):** flera timers samtidigt som ringer även med låst skärm och
  utan nät, med "+1 min" och "Stopp" i notisen och en nedräkning i statusraden (Live Update på
  Android 16). På Samsung visar notisen en egen nedräkning, eftersom One UI annars bara visar
  klockslaget då timern är klar. Timers överlever omstart av appen och telefonen. Kan också
  lämnas till klockappen.
- **Justera tiden:** en timerknapp eller en tid i texten frågar först efter tiden. − och + ändrar
  den (10 s, 1 min eller 5 min åt gången beroende på längden), och "ca 20–25 minuter" erbjuder
  båda tiderna; 25 minuter är förvalt.
- **Kokläge:** "Börja laga" i receptet och "Laga" på kvällens måltid under Idag öppnar ett steg
  per sida med stegets ingredienser i de valda portionerna (går att ändra), stegtexten i stor
  stil (A−/A+) och knappar för stegets tider; en tid i texten går också att trycka på. Aktiva
  timers syns längst ned med paus, "+1 min" och stopp, och ett ringande larm syns tydligt.
  Skärmen hålls på, sidorna bläddras med svep, knappar eller tangentbordets pilar, och kokläget
  kan vara mörkt jämt. Första timern frågar om notiser med en förklaring. På surfplatta och i
  liggande läge står ingredienserna och timerna bredvid steget; en vikbar telefon på bordet
  visar steget upptill och timerna nedtill. Kan larmet bli tyst (notiser avstängda) eller sent
  (exakta larm inte tillåtna) säger kokläget det och leder till rätt inställning.
- **Från timern tillbaka till receptet:** tryck på en timernotis, på larmet eller på timerraden
  som syns på alla flikar, så öppnas kokläget på timerns steg (eller timerlistan för en timer
  utan recept). Steg och timers finns kvar när du vrider telefonen.
- **"Klart!":** sista sidan sparar receptet i Tandoors koklogg med portioner, betyg och
  kommentar, även offline (skickas senare) och i demoläget.
- **Inställningar:** Mer har fått egna sidor för *Synk och lagring* (hur ofta appen synkar i
  bakgrunden, *Ladda ner alla recept* för offline med uppskattad storlek och förlopp, hur mycket
  appen använder och *Rensa bildcache*), *Utseende* (tema som gäller direkt i hela appen,
  dynamisk färg från bakgrundsbilden, textstorlek i kokläget, kokläget alltid mörkt), *Kokläge
  och timers* (timers i Tandem eller i klockappen) och *Behörigheter* (vad appen får göra, med
  en knapp till rätt ställe i Androids inställningar). På surfplattan visas sidorna bredvid
  listan.
- **Diagnostik:** versioner, uppmätt starttid och tid för den senaste fulla synken, och
  *Exportera logg* (utan lösenord, token, serveradress eller recept) via delningsmenyn.
- **Snabbare start:** appen levereras med en baslinjeprofil, så Android kompilerar starten,
  receptlistan och receptvyn i förväg redan vid installationen.
- **Synkproblem syns:** när servern nekar appen en stund eller synken pausar efter många fel
  visas det överst med *Försök igen*.
- **Tandoor 2.7.1:** inloggning med lösenord fungerar mot Tandoor 2.7 (som tog bort den gamla
  inloggningen för appar), och 2.7.1 är testad: appen kör den som 2.6, utan säkert läge.
  Kräver servern ett steg till vid inloggningen (till exempel att e-postadressen bekräftas)
  visar inloggningen vägen till *Klistra in token i stället*. Tandoor 2.7.0 nekar appar att
  skriva och körs därför i säkert läge; uppgradera servern till 2.7.1.
- **Release-röktest:** varje version provar nu också kokläget i release-bygget på en
  Android-emulator: recept offline i flygplansläge, två timers samtidigt som båda larmar på låst
  skärm, vridning mitt i, "Klart!" med betyg och kommentar som skickas exakt en gång när nätet
  kommer tillbaka, och samma sak i demoläget utan server.
- **Larm och synk efter granskningen:** ett larm låter även om larmkanalen satts till "Tyst"
  eller saknar ljud (och kokläget varnar), när två larm ringer tystnar inte det ena när det andra
  stoppas, "Ringde 18:45" blir kvar, en timer över 24 h stannar i Tandem i klockappsläget, "en
  kvarts liter" blir ingen timer medan "ett dygn" och "30 s" blir det, och *Ladda ner alla
  recept* hämtar om recept som ändrats på servern och når alla bilder. En timer som avbryts
  eller rensas kommer aldrig tillbaka och ringer, inte ens om dess larm redan var på väg.
- **Granskningsrättelser i kokläget och skalet:** stegbilder visas i kokläget (även offline,
  och för recept som laddades ned med 0.1.0: de hämtas om en gång vid första synken);
  ringande timers står alltid synliga bredvid ingredienserna; den vikbara telefonen lägger inget
  över vecket; alla knappar i kokläget är 64 dp; TalkBack säger varje nytt steg och varje
  startad timer; varningen om tyst larm säger rätt orsak och öppnar rätt inställning; "Klart!"
  säger när posten väntar (offline, säkert läge, logga in igen); utloggningen varnar för
  ändringar som inte har skickats; kontokortet visar serverns funktioner; timerraden kortar
  aldrig av tiden, och en timer från demoläget öppnar aldrig ett annat kontos recept.

## [0.1.0] – 2026-10-16

Första versionen med recept (Fas 1a, "läsa recept"): bläddra, sök och läs dina recept från
Tandoor, även utan nät. Kokläge, timers och "Klart!" kommer i 0.2; inköpslista och matsedel
(flikarna Veckan och Handla) i Fas 2.

- **Första synken:** efter inloggningen hämtar appen dina recept med förlopp ("Hämtar 312
  recept…"). Du kan fortsätta medan den pågår; sedan synkar appen i bakgrunden ungefär var 15:e
  minut när det finns nät, och när du öppnar appen.
- **Recept:** alla dina recept i rutnät eller lista, med sökning direkt i telefonen (även på
  delar av ord och utan å/ä/ö, "kram" hittar "Krämig") och samtidigt på servern. Filter på
  nyckelord, livsmedel (recept som innehåller alla valda), tid och betyg och "bara nedladdade",
  sortering på namn, nyast, betyg och senast lagat. Dra nedåt för att uppdatera.
- **Receptvyn:** bild, nyckelord, betyg, tider, hur ofta och när det lagades, beskrivning,
  ingredienser och steg. **Portionerna** går att ändra och minns per recept, och mängderna
  räknas om **exakt som i Tandoors webb** (med dina inställningar för bråk och decimaler,
  rubriker, "ingen mängd", plural och mallar som `{{ scale(100) }}` i stegtexten). Tryck på en
  mängd för att se den i en annan enhet när Tandoor har en omräkning. Bocka av ingredienser
  medan du läser. Länkade delrecept öppnas direkt; "Öppna på webben" öppnar receptet i Tandoor.
- **Offline:** "Ladda ner offline" sparar ett recept med bild på telefonen. Nedladdade, planerade
  och nyligen visade recept hålls uppdaterade automatiskt. Utan nät visas *Offline*, sökningen går mot det som
  finns sparat och recept som inte är nedladdade är nedtonade.
- **Idag:** kvällens måltid från matsedeln (*Ikväll*), resten av dagen och imorgon, och
  karusellerna Dina nedladdningar, Ofta lagade, Nya, Nyligen visade och Inte lagat på länge.
- **Surfplatta:** receptlistan och receptet sida vid sida, ingredienser och steg i två kolumner.
- **Serverversion:** appen kontrollerar Tandoors version och kör i *säkert läge* (läsning
  fungerar, ändringar väntar) på en version som inte är testad. Byter servern version får du en
  notis om du har tillåtit notiser för Tandem; annars visar appen en gång "Tandoor uppdaterades
  till …" (en otestad version visas i stället av bannern för säkert läge).
- **Logga in igen:** godtar Tandoor inte längre enhetens inloggning stoppas synken och en banner
  ber dig logga in igen. Loggar du in som samma användare finns allt kvar.
- **Återställningsskärm:** kan inloggningen eller inställningarna inte läsas visas en skärm med
  *Logga in igen*, *Exportera väntande ändringar* och *Rensa appdata* i stället för en krasch.
- **Demoläge** med 14 egna exempelrecept med bilder (på svenska och engelska), en matsedel och
  kokhistorik, så att allt ovan går att prova utan Tandoor. *Återställ demodata* under Mer.
- Recept du öppnar i appen syns nu också under "Nyligen visade" i Tandoor på webben (appen meddelar Tandoor när du öppnar ett recept).
- **Utloggning** tar bort kontots recept och bilder från telefonen; betyget räknas ur din kokhistorik så att sortering och filter på betyg fungerar offline; *Logga in igen* går att avbryta.
- **Tillgänglighet och surfplatta:** TalkBack läser en ingrediensrad som en post med mängden (bråk som 3/16) och receptkort med namnet först; texter bryts i stället för att klippas vid stor text; på surfplatta rullar ingredienser och steg var för sig och nyckelords- och livsmedelsfiltret är sidopaneler; en misslyckad synk visas i receptlistan; Idag leder inte till den ännu tomma fliken Veckan.
- **Release-röktest:** varje version loggar nu också in, väntar ut första synken, söker, skalar,
  laddar ner ett recept och läser det i flygplansläge, och provar demoläget, med just
  release-bygget på en Android-emulator innan den släpps.

## [0.0.2] – 2026-10-10

- **Rättat:** inloggningen kraschade i release-bygget (0.0.1) när man tryckte på *Logga in*.
  R8, som krymper release-bygget, hade av misstag gjort inloggningskoden oanvändbar, något som
  bara syntes i det minifierade bygget. Regeln som skyddar Tandoor-anropen gäller nu alla
  nuvarande och framtida anrop, så felet kan inte komma tillbaka med nästa funktion.
- **Kraschlogg:** kraschar Tandem sparas en kort logg på telefonen (appversion, Android-version,
  enhetsmodell och var i koden det hände; inga lösenord, token eller webbadresser). Nästa gång
  visar välkomstskärmen och Mer *Tandem kraschade förra gången* med *Visa*, *Kopiera*, *Dela* och
  *Ta bort*. Ingenting skickas automatiskt; bara de tre senaste loggarna sparas.
- **Release-röktest på emulator:** varje version loggar nu in (med lösenord och med inklistrad
  token), överlever processdöd och kallstart och loggar ut med just release-bygget på en
  Android-emulator innan den släpps.
- Ett oväntat fel under inloggningen visar nu ett felmeddelande i stället för att stänga appen.
- **Rättat:** loggade man ut med en inklistrad token stod det bara "Utloggad". Nu får man veta att
  token fortfarande gäller och kan raderas i Tandoor (Inställningar → API).
- *Visa detaljer* visar hela klassnamn, så att en felrapport från ett release-bygge går att spåra.
- **Rättat:** "Det här ser inte ut som Tandoor" kunde ibland visas för en riktig Tandoor när
  adressen kontrollerades (svaret lästes på fel tråd).

## [0.0.1] – 2026-10-10

Första versionen (Fas 0): grunden att bygga vidare på. Inga recept, ingen veckoplan och ingen
inköpslista än; de kommer i nästa version.

- **Anslut till din egen Tandoor** (2.6 testad; 2.0–2.5 och nyare versioner fungerar i säkert
  läge). Ange adressen, även med en undersökväg som `example.com/recipes`, eller klistra in en
  länk från webbläsaren. Tydliga fel för fel adress, självsignerade certifikat, blockerad åtkomst
  och för gamla versioner.
- **Inloggning** med användarnamn och lösenord: lösenordet sparas aldrig, appen skapar en egen
  token för den här enheten. Alternativt kan en token från Tandoor (Inställningar → API) klistras
  in; en inklistrad token raderas aldrig av appen.
- **Krypterad lagring** av konto och token (Android Keystore). Kan lagringen inte läsas visas en
  återställningsskärm i stället för en krasch; tillfälliga Keystore-fel raderar ingenting.
- **Appskal med fem flikar** (Idag, Recept, Veckan, Handla, Mer): bottenrad på telefonen,
  navigationsrail på surfplattan och när telefonen ligger ner.
- **Mer:** konto, server och Tandoor-version (kontrolleras igen när appen öppnas, högst var 15:e
  minut), språk (svenska eller engelska, eller systemets språk), tema (system, ljust, mörkt) och
  Om Tandem med licenser. Utloggning återkallar enhetens egen token om du vill.
- **Demoläge** för den som inte har någon Tandoor än.
- Helt på **svenska och engelska**.
