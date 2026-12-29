import { useEffect, useRef, useState } from 'preact/hooks';
import { normalizeBarcode } from '../engine/openFoodFacts';
import { IconClose } from './Icons';

interface DetectedBarcode {
  rawValue: string;
}

interface BarcodeDetectorLike {
  detect: (source: CanvasImageSource) => Promise<DetectedBarcode[]>;
}

type BarcodeDetectorCtor = new (options?: { formats?: string[] }) => BarcodeDetectorLike;

function getDetectorCtor(): BarcodeDetectorCtor | null {
  const ctor = (window as unknown as { BarcodeDetector?: BarcodeDetectorCtor }).BarcodeDetector;
  return typeof ctor === 'function' ? ctor : null;
}

export function barcodeScanSupported(): boolean {
  return (
    typeof navigator !== 'undefined' &&
    typeof navigator.mediaDevices?.getUserMedia === 'function' &&
    getDetectorCtor() !== null
  );
}

interface Props {
  onDetect: (barcode: string) => void;
  onClose: () => void;
}

/**
 * Camera barcode scanning, where the browser can do it. Chrome and Android Chrome ship
 * BarcodeDetector; Safari and Firefox do not, so the caller keeps manual entry as the fallback
 * and only offers this when `barcodeScanSupported()` is true.
 */
export function BarcodeScanner({ onDetect, onClose }: Props) {
  const videoRef = useRef<HTMLVideoElement>(null);
  const [error, setError] = useState<string | null>(null);
  // Kept in a ref so a re-render of the caller does not restart the camera.
  const onDetectRef = useRef(onDetect);
  onDetectRef.current = onDetect;

  useEffect(() => {
    let stream: MediaStream | null = null;
    let timer: number | null = null;
    let stopped = false;

    const stop = () => {
      stopped = true;
      if (timer !== null) window.clearInterval(timer);
      timer = null;
      stream?.getTracks().forEach((track) => track.stop());
      stream = null;
    };

    const Ctor = getDetectorCtor();
    if (!Ctor || typeof navigator.mediaDevices?.getUserMedia !== 'function') {
      setError('This browser cannot scan barcodes. Type the number instead.');
      return stop;
    }

    const detector = new Ctor({
      formats: ['ean_13', 'ean_8', 'upc_a', 'upc_e', 'code_128']
    });

    navigator.mediaDevices
      .getUserMedia({ video: { facingMode: { ideal: 'environment' } }, audio: false })
      .then((nextStream) => {
        if (stopped) {
          nextStream.getTracks().forEach((track) => track.stop());
          return;
        }
        stream = nextStream;
        const video = videoRef.current;
        if (!video) return;
        video.srcObject = nextStream;
        void video.play().catch(() => setError('The camera could not start.'));

        timer = window.setInterval(async () => {
          if (stopped || !videoRef.current || videoRef.current.readyState < 2) return;
          try {
            const found = await detector.detect(videoRef.current);
            for (const candidate of found) {
              const code = normalizeBarcode(candidate.rawValue ?? '');
              if (code) {
                stop();
                onDetectRef.current(code);
                return;
              }
            }
          } catch {
            // A frame that cannot be read is normal; the next tick tries again.
          }
        }, 350);
      })
      .catch((err: unknown) => {
        const name = err instanceof Error ? err.name : '';
        if (name === 'NotAllowedError') setError('Camera permission was declined. Type the barcode instead.');
        else if (name === 'NotFoundError') setError('No camera found. Type the barcode instead.');
        else setError('The camera could not start. Type the barcode instead.');
      });

    return stop;
  }, []);

  return (
    <div class="space-y-2">
      <div class="relative bg-black rounded-xl overflow-hidden border border-[var(--border)] aspect-[4/3] flex items-center justify-center">
        <video ref={videoRef} class="w-full h-full object-cover" playsInline muted autoPlay />
        {error && (
          <div class="absolute inset-0 flex items-center justify-center p-4 text-center text-xs text-[var(--text-secondary)] bg-black/80">
            {error}
          </div>
        )}
        <button
          onClick={onClose}
          class="absolute top-2 right-2 w-9 h-9 rounded-full bg-black/60 text-white flex items-center justify-center"
          aria-label="Stop scanning"
        >
          <IconClose size={15} />
        </button>
      </div>
      {!error && (
        <div class="text-[11px] text-[var(--text-secondary)] text-center">
          Point the camera at the barcode
        </div>
      )}
    </div>
  );
}
