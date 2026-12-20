import React from 'react';
import { motion } from 'framer-motion';

const About: React.FC = () => {
  return (
    <div className="min-h-screen bg-background">
      <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 py-16">
        <motion.div
          initial={{ opacity: 0, y: 20 }}
          animate={{ opacity: 1, y: 0 }}
          transition={{ duration: 0.5 }}
          className="text-center mb-12"
        >
          <h1 className="text-4xl font-bold text-foreground mb-4">About GigFinder</h1>
          <p className="text-xl text-muted-foreground max-w-3xl mx-auto">
            Connecting skilled workers with local communities to provide essential services
          </p>
        </motion.div>

        <div className="grid md:grid-cols-2 gap-12 items-center">
          <motion.div
            initial={{ opacity: 0, x: -50 }}
            whileInView={{ opacity: 1, x: 0 }}
            viewport={{ once: true }}
            transition={{ duration: 0.6 }}
            className="space-y-6"
          >
            <h2 className="text-2xl font-semibold text-foreground">Our Mission</h2>
            <p className="text-muted-foreground">
              At GigFinder, we're dedicated to bridging the gap between skilled workers and local communities. 
              Our platform makes it easy to find reliable help for all your service needs, from home repairs to 
              specialized tasks.
            </p>
            <p className="text-muted-foreground">
              We believe in supporting local economies and providing fair opportunities for skilled workers 
              to showcase their talents and grow their businesses.
            </p>
          </motion.div>

          <motion.div
            initial={{ opacity: 0, x: 50 }}
            whileInView={{ opacity: 1, x: 0 }}
            viewport={{ once: true }}
            transition={{ duration: 0.6, delay: 0.2 }}
            className="bg-muted/20 p-8 rounded-xl"
          >
            <h3 className="text-xl font-semibold text-foreground mb-4">Why Choose Us?</h3>
            <ul className="space-y-4">
              {[
                'Workers are verified with Aadhaar and an address proof',
                'Pay only when the job is done',
                'Live updates on your jobs',
                'Ratings and reviews from customers',
                'Report a problem straight from the job'
              ].map((item, index) => (
                <li key={index} className="flex items-start space-x-3">
                  <div className="flex-shrink-0 w-5 h-5 rounded-full bg-primary/20 flex items-center justify-center mt-0.5">
                    <div className="w-2 h-2 bg-primary rounded-full"></div>
                  </div>
                  <span className="text-muted-foreground">{item}</span>
                </li>
              ))}
            </ul>
          </motion.div>
        </div>

      </div>
    </div>
  );
};

export default About;
