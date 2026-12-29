<img src="docs/duo/icon.png" alt="TboiDroid Duo: una consola con dos pantallas, llorando" width="112" align="left">

# TboiDroid Duo: The Binding of Isaac para Android

**Un port no oficial de Repentance+ para cualquier móvil, tableta o consola, con cooperativo en línea de hasta cuatro y segunda pantalla opcional. Trae tu propia copia del juego.**
<br clear="left">

TboiDroid Duo ejecuta la versión de PC de **The Binding of Isaac: Repentance+** en Android (arm64), sin emulador, sin Wine y sin
Box86. En aparatos con dos pantallas, como la AYN Thor, la otra enseña el mapa, lo que hace cada objeto, el jefe y todo lo que
lleva Isaac, dibujado con el arte del propio juego.

> **Jugad juntos, cerca o lejos.** Hasta cuatro, cada uno en su aparato, desde el menú Online del propio juego. En la misma wifi
> os encontráis solos; a distancia, os pasáis un código una vez. Cada uno necesita su propia copia del juego. También puede
> entrar un amigo desde el PC, con un archivo pequeño junto a su juego. [Cómo se hace](#jugar-con-otros)

<img src="docs/duo/together.webp" alt="La misma partida en cuatro aparatos a la vez: un PC con Windows, otro con Linux, una AYN Thor con sus dos pantallas y un Galaxy S24 Ultra" width="880">

> **No hacen falta dos pantallas.** Un móvil Android normal, una tableta o una consola de una sola pantalla, como una AYN Odin,
> también pueden jugarlo. La segunda es solo un extra para los aparatos que la tienen: sin ella está el juego entero, se ve como
> siempre, no falta nada y no hay que ajustar nada. ¿Sin mando? Hay controles táctiles, y los pones donde quieras.

Está construido sobre [tboi-recomp](https://github.com/caos-obliquo/tboi-recomp), de caos-obliquo, que fue quien primero trajo
el juego a Android. Sin ese trabajo, y los proyectos que hay detrás, este no existiría.

<img src="docs/duo/two-screens.webp" alt="Las dos pantallas en marcha: fichas de objetos, el mapa, una tienda, un jefe, My Stuff, dibujar en el mapa, los archivos de guardado y la elección de personaje" width="880">

[Vídeo, 1:43](https://github.com/espi0207/tboidroid-duo/releases/latest/download/tboidroid-duo.mp4)

## Qué añade TboiDroid Duo

- **Una segunda pantalla que parece del juego.** El mapa del piso tan grande como quepa, monedas, bombas y llaves, todos los
  objetos, todas las estadísticas y lo que queda para el Boss Rush y para Hush. Lo que enseña deja de salir en la de arriba.
- **Lo que hace cada objeto, antes de cogerlo.** Acércate a un objeto, una baratija, una carta o una píldora y abajo sale su
  ficha: calidad, precio, qué hace y para qué transformación cuenta.
- **El jefe, cara a cara.** Su retrato y su vida, cada jefe con su barra.
- **Se puede tocar.** Usa el objeto activo o la carta del bolsillo, lee qué hace cualquier cosa que lleves, pregunta qué es una
  sala o dibuja en el mapa con el dedo: tus notas se quedan en sus salas.
- **Juega con amigos, cerca o lejos.** Hasta cuatro, desde el menú Online del propio juego: en la misma wifi se encuentran solos,
  y por internet, con un código. No hace falta ninguna cuenta. Lo que os enviáis va cifrado.
- **Con un amigo en PC** (nuevo): [TboiDroid Link](pc-link/README.es.md), un archivo junto a su juego. Windows y Linux, con una guía paso a paso.
- **Tus logros, en tu cuenta de Steam**, si quieres y tiene el juego: apruebas un código en la app de Steam y nunca escribes tu contraseña.
  No hace falta para jugar: sin cuenta basta con la carpeta del juego, y el online funciona igual.
- **Una biblioteca de mods** en el menú de inicio, con lo publicado en GameBanana y el nombre de cada autor. También mods en ZIP o en carpeta.
- **No solo en partida.** Las marcas de cada archivo de guardado mientras lo eliges, lo que le falta por vencer a cada
  personaje, cómo desbloquear los que no tienes y un diario con tus últimas partidas.
- **Los logros siguen activos** con los dos mods con los que se entiende: Enhanced Boss Bars, que la app te descarga si quieres,
  y External Item Descriptions.
- **La partida se guarda al salir de la app**, no solo al empezar cada piso.
- **Cinco idiomas:** español, inglés, francés, alemán y ruso, en el menú de inicio, en la segunda pantalla y en las
  descripciones. El juego pone su propia traducción, y también la japonesa, la coreana y la china.
- **Un menú de inicio** con el idioma, los mods, las partidas, la imagen, los botones táctiles y el interruptor de la segunda
  pantalla.

**Aquí no se reparte nada del juego.** La APK (10 MB) no lleva ni código ni archivos suyos: un pequeño traductor convierte **tu**
`isaac-ng.exe` en código ARM64 en tu aparato, una sola vez, en unos segundos. The Binding of Isaac es © Nicalis, Inc. y Edmund
McMillen; este proyecto no tiene relación con ellos ni cuenta con su respaldo. Si te gusta el juego,
[cómpralo](https://store.steampowered.com/app/250900/).

*English version: [README.md](README.md)*

## Capturas

Hechas en una AYN Thor.

<table>
  <tr>
    <td width="33%"><img src="docs/duo/map.webp" alt="Una partida: el juego arriba; abajo, el mapa del piso, lo que lleva Isaac y sus estadísticas"><br><sub>Una partida: el mapa, lo que llevas y tus estadísticas</sub></td>
    <td width="33%"><img src="docs/duo/treasure.webp" alt="Una sala del tesoro: abajo, lo que hace el objeto"><br><sub>Una sala del tesoro: qué hace el objeto, antes de cogerlo</sub></td>
    <td width="33%"><img src="docs/duo/boss.webp" alt="Un jefe: abajo, su retrato y su vida"><br><sub>Un jefe: su retrato y su vida</sub></td>
  </tr>
  <tr>
    <td width="33%"><img src="docs/duo/shop.webp" alt="Una tienda: abajo, la ficha del objeto con su precio"><br><sub>Una tienda: la misma ficha, con el precio</sub></td>
    <td width="33%"><img src="docs/duo/stuff.webp" alt="My Stuff en la pantalla de abajo, con un objeto elegido"><br><sub>My Stuff: toca cualquier cosa para leerla</sub></td>
    <td width="33%"><img src="docs/duo/choose.webp" alt="La página de personajes: abajo, qué hace falta para desbloquear a Judas"><br><sub>Elegir personaje: cómo desbloquear los que no tienes</sub></td>
  </tr>
</table>

<img src="docs/duo/menu.webp" alt="El menú de inicio, en inglés: jugar con otros, partidas, mods, imagen, controles y segunda pantalla" width="620">

## Estado

Se puede jugar. Comprobado en el aparato: importar desde la carpeta de Steam, menús, guardados, una partida completa hasta Mamá, jefes, tiendas,
logros, mods, guardar al salir y Continuar, jugar solo con la pantalla táctil y con una sola pantalla.

| Aparato | GPU | Resultado |
|---|---|---|
| AYN Thor (Android 13), con dos pantallas y con una | Adreno 740 | 60 fps, también con unos sesenta enemigos en la sala |
| Samsung Galaxy S24 Ultra (Android 17), con el dedo y con mando | Adreno 750 | 60 fps |
| Samsung Galaxy A52s 5G (Android 14, 6 GB de memoria), con mando y sin mods | Adreno 642L | 60 fps, también con unos sesenta enemigos en la sala y con jefes; un bajón corto al entrar en algunas salas |

Aún no se ha probado en otros móviles ni consolas: si juegas en uno, cuenta cómo ha ido en un aviso: *Ayuda*, *Exportar el registro*.

Requisitos: cualquier aparato arm64 con Android 11 o posterior, con una pantalla o dos, 1,2 GB libres y Repentance+ **v1.9.7.22** (la que hay ahora en Steam) o **v1.9.7.20**.

Conviene saber:

- Se juega entre aparatos con esta app y con PC que tengan [TboiDroid Link](pc-link/README.es.md); con el resto de la gente de Steam no se puede. Todos necesitáis la misma versión, y sin más mods
  que Enhanced Boss Bars y External Item Descriptions. A distancia depende de la red: si uno de los dos usa datos móviles, funciona; si los usáis los dos, lo normal es que no.
- Con otros mods, el juego bloquea los logros hasta que venzas a Mamá, como en PC.
- Los mods que necesitan REPENTOGON, que se añade al juego de Windows, aquí hacen poco o nada. El menú te dice cuáles son.
- Muchos mods a la vez lo hacen más lento: con unos treinta, unos 45 fps en una sala corriente en una AYN Thor.
- En otros idiomas, parte del menú principal sigue en inglés.
- Lo que hace cada cosa está contrastado con los datos del juego y otras fuentes, pero son unos 1.050 textos en cinco idiomas:
  si alguno está mal, abre un aviso.

## Instalar y jugar

1. Instala la APK de [Releases](../../releases). También puede instalarla y tenerla al día
   [Obtainium](https://github.com/ImranR98/Obtainium): añade `https://github.com/espi0207/tboidroid-duo` como app.
2. En el PC, en Steam: botón derecho en el juego, *Administrar*, *Ver archivos locales*. Copia esa carpeta entera, *The Binding of
   Isaac Rebirth*, a tu aparato.
3. Abre TboiDroid Duo, toca **Importar archivos** y elige la carpeta. Después puedes borrar la copia.
4. Toca **Jugar**. La primera vez prepara el juego a partir de tu copia (con una barra de progreso; unos 12 segundos en una AYN
   Thor).

Para traer tu progreso, copia `rep+persistentgamedata1.dat` de *Steam\userdata\\<un número>\250900\remote* (o, si no usas la nube
de Steam, de *Documentos\My Games\Binding of Isaac Repentance+*) e impórtalo en **Partidas**. También vale una partida de
Rebirth, Afterbirth, Afterbirth+ o Repentance: el juego la convierte. La aplicación guarda copias de tu progreso mientras juegas; **Progreso anterior**, ahí mismo, recupera una.
Activa **Abrir el juego directamente**, en **Aplicación**, para saltarte el menú de inicio; toca la pantalla o pulsa un botón mientras
se abre para volver a él.

### Jugar con otros

- **Cerca:** conectaos a la misma wifi, o a la que comparta uno de vosotros. Uno entra en *Online*, *Public match* y crea una sala; a
  los demás les sale en la lista.
- **Lejos:** en el menú de inicio, *Jugar con otros*, activa *Amigos lejanos* y mándale tu código a tu amigo; añade también
  el suyo. Después, igual que cerca. Si la sala aún no sale, espera unos segundos y actualiza la lista.
- **Con un amigo en PC:** pone un archivo junto a su juego, una sola vez, y usa el mismo menú. [Paso a paso](pc-link/README.es.md#paso-a-paso).
- **Las semillas, las contraseñas de las salas y el chat** se escriben con el teclado de Android, que sale solo. Las semillas se pueden pegar.
- **Daily Run**, solo o en grupo (*Online*, *Daily Run*). Las clasificaciones enseñan solo tus partidas, guardadas en el aparato: no son
  las de Steam, y allí no se envía nada.

Para encontrarse, los dos aparatos dicen su dirección de internet a un pequeño servidor ([`meet/`](meet/worker.js)), que la guarda unos
segundos en memoria; después jugáis directamente, y cada uno puede ver la dirección del otro. Está apagado hasta que lo actives.

**Todos los de Android necesitan la misma versión de la app.** Al abrir el menú *Online* del juego, la app pregunta a GitHub cuál es la
última y te avisa si la tuya es más antigua. No envía nada tuyo ni de tu partida, y sin conexión no dice nada.

External Item Descriptions no hace falta: lo que hace cada cosa ya viene escrito en la app. Si estás suscrito a
[él](https://steamcommunity.com/sharedfiles/filedetails/?id=836319872), la importación lo trae de la carpeta del juego, para tener
sus descripciones en otros idiomas y sobre el juego cuando juegas con una sola pantalla.

## Compilar, cómo funciona y créditos

Están en el [README en inglés](README.md#build).

## Licencia

El código de este repositorio es GPL-3.0 (mira [`LICENSE`](LICENSE)), como los proyectos de los que viene. Puedes
hacer tu propia versión: publica su código con la misma licencia, conserva los créditos y ponle su propio nombre, icono e
identificador. Los componentes de
terceros y sus licencias: [`NOTICE.md`](NOTICE.md). El juego, su código y sus datos no entran ahí y son de sus dueños.
