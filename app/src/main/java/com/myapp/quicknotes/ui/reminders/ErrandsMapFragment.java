package com.myapp.quicknotes.ui.reminders;

import android.annotation.SuppressLint;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.gms.location.LocationServices;
import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.SupportMapFragment;
import com.google.android.gms.maps.model.BitmapDescriptorFactory;
import com.google.android.gms.maps.model.CircleOptions;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.LatLngBounds;
import com.google.android.gms.maps.model.Marker;
import com.google.android.gms.maps.model.MarkerOptions;
import com.myapp.quicknotes.R;
import com.myapp.quicknotes.data.Folder;
import com.myapp.quicknotes.databinding.FragmentErrandsMapBinding;
import com.myapp.quicknotes.reminders.DirectionsIntent;
import com.myapp.quicknotes.reminders.LocationAccess;
import com.myapp.quicknotes.ui.common.Formats;
import com.myapp.quicknotes.ui.common.Screens;
import com.myapp.quicknotes.ui.editor.NoteEditorViewModel;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// Plots all waiting location reminders and nearby-kind errand spots around the user, showing
// open/closed status and offering one-tap Directions, Open note, and Mark done actions.
public class ErrandsMapFragment extends Fragment {
    private static final float DEFAULT_ZOOM = 14f;

    private FragmentErrandsMapBinding binding;
    private ErrandsMapViewModel viewModel;
    @Nullable
    private GoogleMap map;
    @Nullable
    private LatLng userLocation;
    private boolean cameraCentered;
    private ErrandPins.Filter activeFilter = ErrandPins.Filter.ALL;
    private List<ErrandPins.Pin> allPins = Collections.emptyList();
    private final Map<Marker, ErrandPins.Pin> pinByMarker = new HashMap<>();
    @Nullable
    private ErrandPins.Pin selectedPin;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentErrandsMapBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        viewModel = new ViewModelProvider(this).get(ErrandsMapViewModel.class);

        binding.filterChips.setOnCheckedStateChangeListener((group, checkedIds) -> {
            int id = checkedIds.isEmpty() ? R.id.filter_all : checkedIds.get(0);
            if (id == R.id.filter_open) {
                activeFilter = ErrandPins.Filter.OPEN_ONLY;
            } else if (id == R.id.filter_location) {
                activeFilter = ErrandPins.Filter.LOCATION_ONLY;
            } else if (id == R.id.filter_nearby) {
                activeFilter = ErrandPins.Filter.NEARBY_ONLY;
            } else {
                activeFilter = ErrandPins.Filter.ALL;
            }
            hidePinCard();
            renderPins();
        });

        binding.pinClose.setOnClickListener(v -> hidePinCard());
        binding.pinDirectionsButton.setOnClickListener(v -> {
            if (selectedPin != null) {
                startActivity(DirectionsIntent.forPlace(requireContext(),
                        selectedPin.latitude, selectedPin.longitude, selectedPin.placeName));
            }
        });
        binding.pinOpenNoteButton.setOnClickListener(v -> {
            if (selectedPin != null) {
                Screens.open(this, R.id.errandsMapFragment, R.id.noteEditorFragment,
                        NoteEditorViewModel.args(selectedPin.primaryNoteId, Folder.DEFAULT_ID));
            }
        });
        binding.pinDoneButton.setOnClickListener(v -> {
            if (selectedPin != null && selectedPin.type == ErrandPins.PinType.NEARBY) {
                List<Long> ids = selectedPin.reminderIds;
                hidePinCard();
                viewModel.markNearbyDone(ids, () -> {
                    if (binding != null) {
                        Toast.makeText(requireContext(), R.string.nearby_reminder_completed,
                                Toast.LENGTH_SHORT).show();
                        reload();
                    }
                });
            }
        });

        viewModel.getState().observe(getViewLifecycleOwner(), mapState -> {
            allPins = mapState.pins;
            binding.mapProgress.setVisibility(mapState.loading ? View.VISIBLE : View.GONE);
            binding.osmCredit.setVisibility(mapState.hasNearbyPins ? View.VISIBLE : View.GONE);
            renderPins();
        });

        SupportMapFragment mapFragment = (SupportMapFragment)
                getChildFragmentManager().findFragmentById(R.id.errands_map);
        mapFragment.getMapAsync(this::onMapReady);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
        map = null;
        pinByMarker.clear();
        selectedPin = null;
    }

    @SuppressLint("MissingPermission")
    private void onMapReady(GoogleMap readyMap) {
        if (binding == null) {
            return;
        }
        map = readyMap;
        binding.mapTopBar.addOnLayoutChangeListener(
                (v, left, top, right, bottom, ol, ot, or, ob) -> {
                    if (map != null) {
                        map.setPadding(0, bottom, 0, 0);
                    }
                });
        map.setPadding(0, binding.mapTopBar.getBottom(), 0, 0);
        map.setOnMarkerClickListener(marker -> {
            ErrandPins.Pin pin = pinByMarker.get(marker);
            if (pin != null) {
                showPinCard(pin);
            }
            return false;
        });
        map.setOnMapClickListener(latLng -> hidePinCard());

        // Show pinned locations and cached nearby places straight away while location resolves.
        reload();

        if (LocationAccess.hasPreciseLocation(requireContext())) {
            map.setMyLocationEnabled(true);
            LocationServices.getFusedLocationProviderClient(requireContext())
                    .getLastLocation()
                    .addOnSuccessListener(location -> {
                        if (binding == null || location == null) {
                            return;
                        }
                        userLocation = new LatLng(
                                location.getLatitude(), location.getLongitude());
                        if (map != null) {
                            map.moveCamera(CameraUpdateFactory.newLatLngZoom(
                                    userLocation, DEFAULT_ZOOM));
                            cameraCentered = true;
                        }
                        reload();
                    });
        }
    }

    private void reload() {
        Double lat = userLocation != null ? userLocation.latitude : null;
        Double lon = userLocation != null ? userLocation.longitude : null;
        viewModel.load(lat, lon);
    }

    private void renderPins() {
        if (binding == null || map == null) {
            return;
        }
        map.clear();
        pinByMarker.clear();
        List<ErrandPins.Pin> visible = ErrandPins.filter(allPins, activeFilter);
        binding.emptyCard.setVisibility(visible.isEmpty() ? View.VISIBLE : View.GONE);
        if (visible.isEmpty()) {
            return;
        }
        int red = ContextCompat.getColor(requireContext(), R.color.app_bar);
        LatLngBounds.Builder bounds = new LatLngBounds.Builder();
        int pointsInBounds = 0;
        if (userLocation != null) {
            bounds.include(userLocation);
            pointsInBounds++;
        }
        for (ErrandPins.Pin pin : visible) {
            LatLng pos = new LatLng(pin.latitude, pin.longitude);
            bounds.include(pos);
            pointsInBounds++;

            float hue;
            float alpha = 1.0f;
            if (pin.type == ErrandPins.PinType.LOCATION) {
                hue = BitmapDescriptorFactory.HUE_RED;
                if (pin.radiusMeters != null) {
                    map.addCircle(new CircleOptions()
                            .center(pos)
                            .radius(pin.radiusMeters)
                            .strokeColor(red)
                            .strokeWidth(3)
                            .fillColor(ColorUtils.setAlphaComponent(red, 36)));
                }
            } else if (pin.openStatus == ErrandPins.OpenStatus.OPEN) {
                hue = BitmapDescriptorFactory.HUE_GREEN;
            } else if (pin.openStatus == ErrandPins.OpenStatus.CLOSED) {
                hue = BitmapDescriptorFactory.HUE_ORANGE;
                alpha = 0.45f;
            } else {
                hue = BitmapDescriptorFactory.HUE_AZURE;
            }

            Marker marker = map.addMarker(new MarkerOptions()
                    .position(pos)
                    .title(pinTitle(pin))
                    .icon(BitmapDescriptorFactory.defaultMarker(hue))
                    .alpha(alpha));
            if (marker != null) {
                pinByMarker.put(marker, pin);
            }
        }
        if (!cameraCentered && pointsInBounds > 0) {
            cameraCentered = true;
            if (pointsInBounds == 1) {
                ErrandPins.Pin first = visible.get(0);
                map.moveCamera(CameraUpdateFactory.newLatLngZoom(
                        new LatLng(first.latitude, first.longitude), DEFAULT_ZOOM));
            } else {
                LatLngBounds targetBounds = bounds.build();
                int pad = Math.round(64 * getResources().getDisplayMetrics().density);
                binding.getRoot().post(() -> {
                    if (map != null) {
                        map.moveCamera(CameraUpdateFactory.newLatLngBounds(targetBounds, pad));
                    }
                });
            }
        }
    }

    private void showPinCard(ErrandPins.Pin pin) {
        if (binding == null) {
            return;
        }
        selectedPin = pin;
        binding.pinTitle.setText(pinTitle(pin));
        if (pin.openStatus == ErrandPins.OpenStatus.OPEN) {
            binding.pinStatus.setVisibility(View.VISIBLE);
            binding.pinStatus.setText(R.string.status_open);
            binding.pinStatus.setTextColor(0xFF2E7D32);
        } else if (pin.openStatus == ErrandPins.OpenStatus.CLOSED) {
            binding.pinStatus.setVisibility(View.VISIBLE);
            binding.pinStatus.setText(R.string.status_closed);
            binding.pinStatus.setTextColor(0xFFC62828);
        } else {
            binding.pinStatus.setVisibility(View.GONE);
        }
        StringBuilder subtitle = new StringBuilder();
        subtitle.append(String.join(", ", pin.noteTitles));
        if (pin.placeKind != null) {
            subtitle.append(" · ").append(Formats.capitalized(pin.placeKind));
        }
        if (pin.distanceMeters != null) {
            subtitle.append(" · ").append(Formats.distance(requireContext(), pin.distanceMeters));
        }
        binding.pinSubtitle.setText(subtitle.toString());
        binding.pinDoneButton.setVisibility(
                pin.type == ErrandPins.PinType.NEARBY ? View.VISIBLE : View.GONE);
        binding.pinCard.setVisibility(View.VISIBLE);
    }

    private void hidePinCard() {
        selectedPin = null;
        if (binding != null) {
            binding.pinCard.setVisibility(View.GONE);
        }
    }

    private String pinTitle(ErrandPins.Pin pin) {
        if (pin.placeName != null && !pin.placeName.isEmpty()) {
            return pin.placeName;
        }
        if (pin.placeKind != null && !pin.placeKind.isEmpty()) {
            return Formats.capitalized(pin.placeKind);
        }
        return pin.primaryNoteTitle;
    }
}
