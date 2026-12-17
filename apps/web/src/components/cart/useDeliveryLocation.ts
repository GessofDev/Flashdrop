import { useEffect, useState } from 'react';

import { GeocodeError, geocodeAddress } from '@/lib/geocode';
import type { Coordinates } from '@/lib/geolocation';
import { LocationError, requestBrowserLocation } from '@/lib/geolocation';

/** Message shown when the customer resolved the location of the destination. */
const LOCATION_CONFIRMED_MESSAGE =
  'Ubicación confirmada: el envío se calcula con tu ubicación.';

/** Message shown when the location comes from the last order of the customer. */
const SAVED_LOCATION_MESSAGE = 'Usamos la dirección de tu último pedido.';

/**
 * Message shown when the address typed no longer matches the address that
 * was searched.
 *
 * The place found belongs to the old text, so it is dropped: an order must
 * never travel with one address and the place of another (QA de casos de
 * borde, X01).
 */
export const SEARCH_AGAIN_MESSAGE =
  'Cambiaste la dirección: presiona «Buscar dirección» para confirmar la nueva ubicación.';

/**
 * Message shown when the address changed after the browser gave the
 * location.
 *
 * The position of the browser is where the customer is, not the text it
 * typed, so it stays; the app says it out loud.
 */
const ADDRESS_CHANGED_MESSAGE =
  'Cambiaste la dirección después de confirmar la ubicación: puede que no coincidan.';

/** Message shown when the browser does not answer with a position. */
const LOCATION_FAILED_MESSAGE =
  'No se pudo obtener tu ubicación. Puedes buscar la dirección escrita.';

/** Message shown when the geocoder does not answer. */
const GEOCODE_FAILED_MESSAGE = 'No se pudo buscar la dirección. Inténtalo de nuevo.';

/** Where the coordinates came from. */
type LocationSource = 'browser' | 'search' | 'saved';

export interface DeliveryLocationState {
  /**
   * Coordinates the order can use, or null when there are none or they no
   * longer belong to the address typed.
   */
  coordinates: Coordinates | null;
  /** Whether the browser is answering. */
  locating: boolean;
  /** Whether the geocoder is answering. */
  searching: boolean;
  /** Message of the last attempt, or null when there was none. */
  message: string | null;
  /** Whether the last attempt failed. */
  failed: boolean;
  /**
   * Message shown when the address changed after the location was confirmed,
   * or null when there is nothing to warn about.
   */
  addressChangedMessage: string | null;
  /** Ask the browser where the customer is. */
  useBrowserLocation: () => Promise<void>;
  /** Resolve the address the customer typed into coordinates. */
  searchAddress: () => Promise<void>;
  /** Forget the location, to start with another address. */
  reset: () => void;
}

/** Address and place the checkout starts with, such as the last order's. */
export interface InitialLocation {
  address: string;
  coordinates: Coordinates;
}

/**
 * Coordinates of the destination of the checkout.
 *
 * The browser answers first and the geocoding of the address typed is the
 * fallback, so the customer always has a way to resolve the location the
 * backend needs. A place found by searching belongs to the text searched:
 * when the text changes the place is dropped until the customer searches
 * again.
 */
export function useDeliveryLocation(
  address: string,
  onCoordinatesChange: (coordinates: Coordinates | null) => void,
  initial: InitialLocation | null = null,
): DeliveryLocationState {
  const [coordinates, setCoordinates] = useState<Coordinates | null>(
    initial?.coordinates ?? null,
  );
  const [source, setSource] = useState<LocationSource | null>(initial === null ? null : 'saved');
  const [locating, setLocating] = useState(false);
  const [searching, setSearching] = useState(false);
  const [message, setMessage] = useState<string | null>(
    initial === null ? null : SAVED_LOCATION_MESSAGE,
  );
  const [failed, setFailed] = useState(false);
  const [confirmedAddress, setConfirmedAddress] = useState<string | null>(
    initial?.address ?? null,
  );

  const textChanged =
    coordinates !== null &&
    confirmedAddress !== null &&
    address.trim() !== confirmedAddress.trim();
  const tiedToText = source === 'search' || source === 'saved';
  const usable = textChanged && tiedToText ? null : coordinates;

  // The panel quotes with the coordinates the order can use, and only with
  // those.
  useEffect(() => {
    onCoordinatesChange(usable);
    // The panel compares the values, so the object identity does not matter.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [usable?.latitude, usable?.longitude, onCoordinatesChange]);

  /** Keep the coordinates the customer resolved. */
  const acceptCoordinates = (resolved: Coordinates, from: LocationSource): void => {
    setCoordinates(resolved);
    setSource(from);
    setMessage(LOCATION_CONFIRMED_MESSAGE);
    setFailed(false);
    setConfirmedAddress(address);
  };

  /** Drop the place: a failed search must not leave the previous one behind. */
  const dropCoordinates = (): void => {
    setCoordinates(null);
    setSource(null);
    setConfirmedAddress(null);
  };

  /** Ask the browser where the customer is. */
  const useBrowserLocation = async (): Promise<void> => {
    setLocating(true);
    setMessage(null);

    try {
      acceptCoordinates(await requestBrowserLocation(), 'browser');
    } catch (cause) {
      setMessage(cause instanceof LocationError ? cause.message : LOCATION_FAILED_MESSAGE);
      setFailed(true);
    } finally {
      setLocating(false);
    }
  };

  /** Resolve the address the customer typed into coordinates. */
  const searchAddress = async (): Promise<void> => {
    setSearching(true);
    setMessage(null);

    try {
      acceptCoordinates(await geocodeAddress(address), 'search');
    } catch (cause) {
      dropCoordinates();
      setMessage(cause instanceof GeocodeError ? cause.message : GEOCODE_FAILED_MESSAGE);
      setFailed(true);
    } finally {
      setSearching(false);
    }
  };

  const reset = (): void => {
    dropCoordinates();
    setMessage(null);
    setFailed(false);
  };

  let addressChangedMessage: string | null = null;

  if (textChanged) {
    addressChangedMessage = tiedToText ? SEARCH_AGAIN_MESSAGE : ADDRESS_CHANGED_MESSAGE;
  }

  return {
    coordinates: usable,
    locating,
    searching,
    // "Ubicación confirmada" is no longer true once the place was dropped.
    message: textChanged && tiedToText && !failed ? null : message,
    failed,
    addressChangedMessage,
    useBrowserLocation,
    searchAddress,
    reset,
  };
}
