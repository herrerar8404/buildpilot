package com.acdiorr.buildpilot.controller;

import com.acdiorr.buildpilot.dto.QuotationRequestDto;
import com.acdiorr.buildpilot.dto.QuotationRoomDto;
import com.acdiorr.buildpilot.entity.Project;
import com.acdiorr.buildpilot.entity.Quotation;
import com.acdiorr.buildpilot.exception.GlobalExceptionHandler;
import com.acdiorr.buildpilot.mapper.QuotationMapper;
import com.acdiorr.buildpilot.repository.ElementMaterialRepository;
import com.acdiorr.buildpilot.repository.ProjectRepository;
import com.acdiorr.buildpilot.repository.QuotationRepository;
import com.acdiorr.buildpilot.service.QuotationDetailService;
import com.acdiorr.buildpilot.service.QuotationPdfService;
import com.acdiorr.buildpilot.service.impl.QuotationServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.Arguments;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

/** Exercises the real quotation service through MVC and the application's error advice. */
class QuotationValidationHttpTest {
    private final QuotationRepository quotations = mock(QuotationRepository.class);
    private final ProjectRepository projects = mock(ProjectRepository.class);
    private final QuotationMapper mapper = mock(QuotationMapper.class);
    private final QuotationDetailService details = mock(QuotationDetailService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        var structuralEstimates = mock(com.acdiorr.buildpilot.service.QuotationStructuralEstimateService.class);
        when(structuralEstimates.present(any(), any())).thenAnswer(invocation -> invocation.getArgument(1));
        var service = new QuotationServiceImpl(quotations, projects,
                mock(ElementMaterialRepository.class), mapper, details, structuralEstimates);
        mvc = standaloneSetup(new QuotationController(service, mock(QuotationPdfService.class)))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        var project = Project.builder().id(1L).build();
        var quotation = Quotation.builder().id(2L).project(project)
                .laborCost(BigDecimal.ZERO).indirectCost(BigDecimal.ZERO).profitMargin(BigDecimal.ZERO).build();
        when(projects.findById(1L)).thenReturn(Optional.of(project));
        when(quotations.findLockedById(2L)).thenReturn(Optional.of(quotation));
        when(mapper.toEntity(any(), any())).thenAnswer(invocation -> {
            QuotationRequestDto request = invocation.getArgument(0);
            quotation.setCoverageScope(request.getCoverageScope());
            return quotation;
        });
        doAnswer(invocation -> {
            QuotationRequestDto request = invocation.getArgument(0);
            quotation.setCoverageScope(request.getCoverageScope());
            return null;
        }).when(mapper).updateEntityFromDto(any(), any());
        var element = new QuotationRoomDto.Element(10L, "Muro", "WALL", BigDecimal.ONE,
                "M2", BigDecimal.ZERO, List.of());
        when(details.getRooms(1L)).thenReturn(List.of(new QuotationRoomDto(3L, "Sala", 4L,
                "Planta baja", BigDecimal.ZERO, List.of(element))));
    }

    static Stream<Arguments> invalidScopes() {
        String entry = """
                {"elementId":10,"disposition":"INCLUDED","basisQuantity":1,
                 "materialsRequired":false,"labor":{"required":false},"equipment":{"required":false}}
                """.strip();
        String expensive = entry.replace("\"labor\":{\"required\":false}",
                "\"labor\":{\"required\":true,\"quantity\":99999999,\"unit\":\"hora\",\"unitPrice\":9999999999}");
        return Stream.of(false, true).flatMap(update -> Stream.of(
                Arguments.of(update, entry + "," + entry, "Elemento de cobertura desconocido o duplicado: 10"),
                Arguments.of(update, entry.replace("\"elementId\":10", "\"elementId\":999"),
                        "Elemento de cobertura desconocido o duplicado: 999"),
                Arguments.of(update, expensive, "El total de la cotización excede el límite monetario permitido.")));
    }

    @ParameterizedTest
    @MethodSource("invalidScopes")
    void rejectsInvalidScopeWithActionableBadRequest(boolean update, String entries, String message) throws Exception {
        String path = update ? "/api/v1/quotations/2" : "/api/v1/projects/1/quotation";
        String body = """
                {"laborCost":0,"indirectCost":0,"profitMargin":0,
                 "coverageScope":{"description":"Solo muros","entries":[%s]}}
                """.formatted(entries);
        mvc.perform((update ? put(path) : post(path)).contentType("application/json").content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value(message))
                .andExpect(jsonPath("$.path").value(path));
        verify(quotations, never()).save(any());
    }

    @Test
    void unexpectedFailuresStillReturnGenericInternalServerError() throws Exception {
        when(quotations.findLockedById(2L)).thenThrow(new IllegalStateException("private database detail"));
        mvc.perform(get("/api/v1/quotations/2"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("An unexpected error occurred"));
    }
}
