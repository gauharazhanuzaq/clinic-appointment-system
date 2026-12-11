package kz.clinic.schedule.room;

import jakarta.validation.Valid;
import kz.clinic.schedule.room.RoomDtos.RoomRequest;
import kz.clinic.schedule.room.RoomDtos.RoomResponse;
import jakarta.servlet.http.HttpServletRequest;
import kz.clinic.common.web.Locations;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping({"/api/v1/rooms", "/api/rooms"})
public class RoomController {

    private final RoomService service;

    public RoomController(RoomService service) {
        this.service = service;
    }

    /** 201 with a Location header pointing at the new room. */
    @PostMapping
    public ResponseEntity<RoomResponse> create(@Valid @RequestBody RoomRequest req, HttpServletRequest request) {
        RoomResponse created = RoomResponse.from(service.create(req));
        return ResponseEntity.created(Locations.of(request, created.id())).body(created);
    }

    @GetMapping
    public List<RoomResponse> list(@RequestParam(defaultValue = "true") boolean activeOnly) {
        return service.list(activeOnly).stream().map(RoomResponse::from).toList();
    }

    @GetMapping("/{id}")
    public RoomResponse get(@PathVariable Long id) {
        return RoomResponse.from(service.get(id));
    }

    @PutMapping("/{id}")
    public RoomResponse update(@PathVariable Long id, @Valid @RequestBody RoomRequest req) {
        return RoomResponse.from(service.update(id, req));
    }

    @DeleteMapping("/{id}")
    public RoomResponse deactivate(@PathVariable Long id) {
        return RoomResponse.from(service.deactivate(id));
    }
}
