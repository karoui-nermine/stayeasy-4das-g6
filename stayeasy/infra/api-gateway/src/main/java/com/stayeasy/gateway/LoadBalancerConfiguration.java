package com.stayeasy.gateway;



import org.springframework.cloud.loadbalancer.annotation.LoadBalancerClient;
import org.springframework.context.annotation.Configuration;

@Configuration
@LoadBalancerClient(name = "accommodation", configuration = AccommodationLoadBalancerConfig.class)
public class LoadBalancerConfiguration {
}