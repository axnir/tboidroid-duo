# TboiDroid Link

[English](README.md)

Un solo archivo, `winmm.dll`, para que un amigo que juega a The Binding of Isaac: Repentance+ en PC pueda estar en la misma sala que la gente
con TboiDroid Duo. Está hecho para las versiones **v1.9.7.22** y **v1.9.7.20** del juego de Steam; con cualquier otra no hace nada.

## Paso a paso

Necesitas Repentance+ en tu propia cuenta de Steam. Esto se hace una sola vez.

**1. Abre la carpeta del juego.** En Steam: clic derecho en el juego, *Administrar*, *Ver archivos locales*.

**2. Pon ahí `winmm.dll`**, de la [página de descargas](https://github.com/espi0207/tboidroid-duo/releases), junto a `isaac-ng.exe`:

```
The Binding of Isaac Rebirth
├── isaac-ng.exe
├── winmm.dll        <- aquí
└── resources …
```

**3. Solo en Linux o Steam Deck:** clic derecho en el juego, *Propiedades*, y escribe esto en los *parámetros de lanzamiento*:

```
WINEDLLOVERRIDES="winmm=n,b" %command%
```

**4. Abre el juego desde Steam, como siempre.** Si Windows pregunta si el juego puede usar la red, di que sí: si no, los demás dejan de ver
las salas que crees al cabo de un minuto. En las suyas puedes entrar igual.

**5. Apaga tus mods**, en el menú *Mods* del juego, y vuelve a abrirlo. Con mods puestos, la versión de PC no deja entrar en *Online*.

**6. Todos en la misma wifi o red**, o en la zona wifi del móvil de uno. Entrad en *Online*, *Public match*:

| *Public match* | Las salas, y cuántos hay dentro | Hasta cuatro |
|---|---|---|
| ![El menú Online del juego](../docs/duo/pc-menu.webp) | ![La lista, con una sala y un jugador de cuatro](../docs/duo/pc-list.webp) | ![Una sala con un PC con Windows, otro con Linux, una AYN Thor y un móvil](../docs/duo/pc-room.webp) |

Uno crea la sala (**Tabulador**), da igual quién; los demás la eligen y entran (**Intro**). Si aún no sale, actualizad la lista (**Q**).
Cada uno elige personaje y avisa de que está listo (**Tabulador**).

Los demás ven el nombre que tienes en Steam. Si quieres otro, escríbelo detrás de `name=` en `tboidroid-link.ini`, que aparece en esa carpeta, y vuelve a abrir el juego.

### Si tu amigo no está en casa

1. Abre el juego una vez con el archivo puesto y ciérralo. Ahora hay un `tboidroid-link.ini` en la misma carpeta. Ábrelo con el Bloc de notas.
2. `your_code=` es tu código: mándaselo a tu amigo, que lo añade en TboiDroid Duo: *Jugar con otros*, *Jugar con amigos lejanos*, *Añadir a un amigo*.
3. Escribe el suyo en `friends=`, con espacios entre ellos si son varios, y guarda.
4. Vuelve a abrir el juego. A partir de ahí, igual que en casa. Si la sala no sale en la lista, espera unos segundos y actualízala.

No mandes a nadie la línea que empieza por `key=`: quien la tenga puede hacerse pasar por ti.

### Para volver a las salas de Steam

Mientras el archivo esté ahí, el menú Online es para TboiDroid Duo y para otros PC que lo tengan, no para el resto de Steam. Pon `on=0` en
`tboidroid-link.ini`, o quita `winmm.dll`, y vuelve a abrir el juego. Lo demás del juego sigue como siempre. Los otros archivos que deja
son `tboidroid-link.ini`, `tboidroid-link.log` y `duo-player.txt`; se pueden borrar.

### Si algo no va

- **La lista sale vacía:** todos en la misma wifi (no en una de invitados, que separa los aparatos) y con TboiDroid Duo 0.3.0 o posterior (0.3.1 para la v1.9.7.22).
- **No te deja entrar en *Online*:** tienes mods puestos. Paso 5.
- **Es como si el archivo no estuviera:** si no hay un `tboidroid-link.log` en la carpeta, el juego no lo ha abierto. Repasa el paso 2, y el 3 en Linux.
- **Tu amigo no puede entrar, o la partida se separa:** todos necesitáis la misma versión del juego (la v1.9.7.22 es la que hay ahora en Steam) y ningún mod que cambie cómo se juega.
- Si sigue sin ir, abre un aviso con el `tboidroid-link.log`. Nunca con el `.ini`, que lleva tu clave.

## Qué hace y qué no

- No cambia nada del juego ni de Steam en el disco. En memoria, contesta por las salas online en lugar de Steam, y toma los senos y
  logaritmos de musl, para que a todos los juegos de una sala les salgan los mismos números.
- Sigues necesitando el juego en tu cuenta de Steam: sin él no arranca, como siempre.
- Lo que os mandáis los jugadores va cifrado, y solo escucha mientras el juego está abierto.
- No cojas un `winmm.dll` de ningún otro sitio: el juego ejecutaría cualquier programa con ese nombre que haya en la carpeta. Compara el
  SHA-256 con el de la página de descargas, o compílalo tú: `pc-link/build.sh`.

## Qué está probado

- Abierto desde Steam como siempre, con su cuenta: en Windows 11 y en Linux con Proton 9, cada uno con una AYN Thor y un móvil, creando la sala y entrando en ella.
- Windows 11, el juego de Windows en Linux con Wine, una AYN Thor y un Galaxy S24 Ultra en la misma sala, los cuatro en la misma red: peleas, tienda,
  jefes y tres pisos, con la sala creada en Android y en Windows. Las cuatro partidas siguieron iguales, y los PC a 60 fotogramas por segundo.
- Un PC en casa, con Linux y Wine, y un móvil con datos, creando la sala uno y otro.
- **Sin probar aún:** una Steam Deck de verdad.
