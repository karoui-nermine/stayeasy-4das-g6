package com.stayeasy.colocation.dto;

import lombok.Data;
import java.util.List;

@Data
public class SharedStayPageResponse {
    private List<SharedStayResponse> items;
    private int page;
    private int size;
    private long totalElements;
    private int totalPages;
}
