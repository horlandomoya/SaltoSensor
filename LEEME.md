# SaltoSensor · app nativa de Android

Versión nativa de SaltoSensor. Lee el acelerómetro directamente con `SensorManager`
a la máxima frecuencia del teléfono (habitualmente 100–500 Hz), en lugar de los ~60 Hz
del navegador.

## Qué hace

Tres pestañas abajo: **Salto**, **Encoder** y **Protocolo**.

- **Salto:** CMJ, SJ, Abalakov (altura por tiempo de vuelo, h = g·t²/8) y **RSI 10/5**
  (promedio de los 5 mejores RSI = altura / tiempo de contacto). Gráfico de la señal con el vuelo marcado.
- **Encoder:** con el teléfono fijo a la barra calcula, por repetición, la velocidad media
  concéntrica (MCV), la velocidad pico, el recorrido (ROM) y la pérdida de velocidad de la serie.
  Ejercicios: sentadilla, press banca, peso muerto u otro; registra la carga en kg.
- **Protocolo:** instrucciones ilustradas de colocación del teléfono, cada test de salto,
  aterrizaje, criterios de intento no válido, calibración y ejecución del encoder.
- Muestra la **frecuencia de muestreo real** de cada registro.
- **Exportar CSV** guarda en `Descargas/SaltoSensor`:
  - `SaltoSensor_saltos_…csv`: un intento por fila.
  - `SaltoSensor_encoder_…csv`: una repetición por fila.
  - `SaltoSensor_senal_…csv`: señal cruda (t, ax, ay, az, magnitud) de todos los registros.

## Cómo obtener el APK sin instalar nada (GitHub, gratis)

1. Crea una cuenta en github.com (si no tienes) e inicia sesión desde un computador.
2. Arriba a la derecha: **+ → New repository**. Nombre: `SaltoSensor`. Marca *Private* si quieres. **Create repository**.
3. En el repositorio vacío, haz clic en **uploading an existing file**.
4. Descomprime el zip y **arrastra todo el contenido de la carpeta `SaltoSensor-Android`**
   (no la carpeta misma, sino lo que hay dentro). Pulsa **Commit changes**.
5. Revisa que se haya subido la carpeta **`.github`**. En Mac y Windows las carpetas que
   empiezan con punto pueden quedar ocultas y no subirse. Si no aparece:
   - **Add file → Create new file**.
   - En el nombre escribe exactamente: `.github/workflows/build.yml`
   - Pega el contenido del archivo `build.yml` incluido en el zip y pulsa **Commit changes**.
6. Ve a la pestaña **Actions**. Verás "Compilar APK" ejecutándose (tarda 3–6 minutos).
7. Cuando aparezca el check verde, entra a la ejecución y, abajo en **Artifacts**,
   descarga **SaltoSensor-APK**. Es un zip que contiene `app-debug.apk`.
8. Pasa el APK al teléfono, ábrelo y acepta "instalar apps de origen desconocido".
   Si tenías la versión PWA instalada, esta se instala aparte (no la reemplaza).

Si el paso 6 sale en rojo, copia el mensaje de error y pégamelo en el chat.

## Alternativa: Android Studio

Abre la carpeta `SaltoSensor-Android` con **File → Open**, espera la sincronización y
usa **Build → Build App Bundle(s) / APK(s) → Build APK(s)**.

## Notas para la validación

- El umbral de vuelo es 0,4 g (`JumpDetector.DEFAULT_THRESHOLD`). El despegue y el
  aterrizaje se interpolan entre muestras.
- En pruebas con señal simulada, el error atribuible solo al muestreo fue de hasta
  1,5 cm a 60 Hz y 0,2 cm a 400 Hz. El error real debe medirse en el estudio frente
  al instrumento de referencia.
- Encoder (señal simulada a 200–400 Hz): velocidad pico y ROM casi exactos; MCV
  sobreestimada ~0,02 m/s. A 60 Hz el error aumenta. Requiere pausa de 1–2 s arriba
  entre repeticiones para corregir la deriva.
- Los acelerómetros tienden a sobreestimar la altura por la flexión de tobillo y
  rodilla al caer: estandarizar el aterrizaje con piernas extendidas.
