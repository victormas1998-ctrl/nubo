# Nubo 🦎: tu ajolote de bolsillo que aprende

Es una app Android nativa (Kotlin y Jetpack Compose), sin anuncios ni cuentas. Todo se guarda solo en tu móvil.

## Cómo conseguir el APK (elige una forma)

### A) Sin instalar nada, con GitHub (recomendada)
1. Crea una cuenta gratis en github.com y pulsa **New repository**. Ponle un nombre como «nubo» y créalo.
2. Pulsa **uploading an existing file** y arrastra **todo el contenido** de esta carpeta, incluida la carpeta oculta `.github`.
3. Espera 5-8 minutos y ve a la pestaña **Actions** → la última ejecución → **Artifacts** → descarga **Nubo-apk**.
4. Pasa `app-debug.apk` al móvil, ábrelo y acepta «instalar apps de origen desconocido».

### B) Con Android Studio en tu ordenador
1. Instala Android Studio (gratis) y abre esta carpeta con *File → Open*.
2. Espera a que termine la sincronización y pulsa ▶ con el móvil conectado por USB. También puedes usar *Build → Build APK(s)*.

Requisitos: Android 8.0 o superior.

## Qué hace
| | |
|---|---|
| 🧭 **5 pestañas** | Nubo (chat), Jugar (comer, cuidar y jugar), Saber (enciclopedia con buscador y lo aprendido), Mapa y Estilo |
| 🚶 **Pasea libremente** | Camina solo por su escenario, se gira y se para a mirar. Se puede desactivar |
| 🚪 **Sale a tu pantalla** | Al minimizar la app sale a pasear por encima de las demás, y al volver regresa a casa solo |
| 🍿 **Ve vídeos contigo** | Mientras pasea por tu pantalla, si pones un vídeo o música se sienta en una esquina a verlo y reacciona al tema del título: terror, animales, fútbol, música, cocina… Después te pregunta qué te pareció. Necesita «Acceso a notificaciones», aunque no lee tus notificaciones, solo el título |
| 💬 **Ideas para hablar** | Una fila de temas sugeridos según lo que habéis visto, tus gustos, lo que quiere saber de ti y la hora del día |
| 🌙 **Duerme contigo** | Se acuesta a tu hora, se despierta con tu alarma y guarda silencio mientras duermes o con «No molestar» |
| 🦎 **Ajolote vivo** | Respira, parpadea, mueve las branquias y la cola, y camina. Sus ojos te siguen al inclinar el móvil |
| 👆 **Gestos** | Tocar le hace cosquillas, el doble toque le hace saltar, mantener pulsado es un abrazo y deslizar es una caricia. Si lo agitas se marea, a oscuras se duerme y si tapas el sensor se asusta |
| 🎆 **Efectos** | Corazones, comida que cae, estrellas, confeti y notas musicales. El móvil vibra con cada reacción |
| 🏞️ **6 escenarios animados** | Cielo real, que cambia con la hora (de noche salen la luna y las estrellas), prado, playa, espacio, bosque con luciérnagas y nieve |
| 🎨 **Personalización** | 16 colores y 6 especies (ajolote, gato, conejo, osito, cuernitos o liso). Además, 5 tipos de ojos, 5 estampados y 10 accesorios. Muchas opciones se desbloquean al subir de nivel |
| 🍎 **Tipo Tamagotchi** | Tiene energía y felicidad, que bajan aunque la app esté cerrada. Gana XP y sube de nivel: crece en el nivel 3 y evoluciona en el 6. Hay rachas diarias 🔥 y 24 logros 🏆 |
| 📚 **Sabe cosas de serie** | Trae una enciclopedia de 152 temas: espacio, ciencia, cuerpo humano, animales, geografía, historia, tecnología, mates, comida y bienestar |
| 🧠 **Aprende de ti** | «Aprende que X es Y», «mi comida favorita es…», «me gusta…». Te hace preguntas por su cuenta, recuerda lo que no sabía cuando se lo explicas y te pone a prueba con un quiz sobre lo que le enseñaste |
| 🤝 **Ayuda de Claude** (opcional, con internet) | Si no sabe algo, me lo pregunta a mí (Claude) y guarda la respuesta para contestar después sin conexión. También entiende «pregúntale a Claude …». Necesita una clave de API |
| 🐾 **Juega en tu pantalla** | Sale de la app y pasea por encima de las demás. Puedes arrastrarlo, soltarlo para que caiga y cazar galletas que aparecen para que se las coma. Con doble toque abre la app y manteniéndolo pulsado vuelve a casa |
| 🎮 **Juegos** | Piedra, papel o tijera, adivina el número, adivinanzas, quiz, cara o cruz y dados |
| 🛠️ **Herramientas** | Temporizadores, alarmas, recordatorios con notificación, linterna, contador de pasos y calculadora |
| 🔑 **Buscar objetos** | «Dejé las llaves en el cajón» y luego «¿Dónde están las llaves?» |
| 📍 **Mapa propio** | Dibuja su propio mapa con los sitios por los que pasáis. Puedes decirle «Guarda este sitio como casa», «He aparcado aquí» o «Llévame a casa», y una brújula te guía |
| 🗺️ **Google Maps** | «Busca farmacias» o «Llévame a la playa» |
| 📔 **Diario de emociones** | «Hoy me siento…» y te responde con cariño. Además puede resumirte tu semana |
| 🗣️ **Voz** | Lee en voz alta sus respuestas y puedes hablarle con el 🎤, todo sin conexión si tienes las voces en español descargadas |
| 🛡️ **Filtros** | Rechaza temas peligrosos y para adultos, y ante temas delicados responde con cariño y da el 024 |
| ✈️ **Sin conexión** | Todo funciona sin internet salvo la ayuda de Claude. El GPS no necesita datos |

## Cerebro IA sin conexión (opcional)
Para que conteste **cualquier pregunta sin internet**, importa un modelo `.task` de MediaPipe en **Estilo → Importar modelo**. Por ejemplo **Gemma 3 1B int4**, de unos 550 MB, que está en Kaggle o en Hugging Face (`litert-community`). Se recomiendan 6 GB de RAM o más.

## Optimización
- Todo se dibuja con código, sin imágenes. Las animaciones solo repintan, sin recomponer la interfaz, y las partículas solo animan mientras existen.
- Los sensores y el GPS se apagan al salir de la app. El GPS va a baja frecuencia en el chat y a alta frecuencia solo en el mapa; la brújula solo funciona con el mapa abierto. Los pasos se cuentan por lotes con el chip de bajo consumo.
- Los recordatorios usan alarmas inexactas para no gastar batería. El APK de release usa R8.

## Archivos
- `Brain.kt`: entiende las frases, aprende, juegos, herramientas, enciclopedia, filtros y pensamientos espontáneos
- `assets/conocimiento.json`: la enciclopedia incluida, que puedes ampliar con el mismo formato
- `Memory.kt`: la memoria persistente
- `PetViewModel.kt`: el estado del Tamagotchi, los logros y las rachas
- `ClaudeHelper.kt`: la ayuda de Claude por internet
- `LocalLlm.kt`: la IA local
- `OverlayService.kt`: el paseo por la pantalla y el minijuego de galletas
- `Tools.kt`: linterna, alarmas, recordatorios y voz
- `Sensors.kt`: sensores, pasos y GPS
- `ui/Creature.kt`: el personaje
- `ui/Scene.kt`: los escenarios
- `ui/FxLayer.kt`: los efectos
- `ui/HomeScreen.kt`, `ui/MapScreen.kt` y `ui/StyleScreen.kt`: las pantallas
